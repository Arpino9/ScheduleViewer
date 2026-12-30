package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.BookRecordService;
import com.scheduleviewer.domain.entity.BookEntity;
import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.books.BooksService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

/**
 * 読書記録と Google Books 検索
 */
@RestController
@RequestMapping("/api/books")
public record BooksController(BooksService booksService, CalendarService calendar,
                              GoogleAuthService auth, BookRecordService records) {
    @GetMapping("/records")
    public List<BookEntity> daily(@RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return calendar.findByDate(date).stream().filter(CalendarEventsEntity::isBook)
                .map(records::parse).toList();
    }

    @GetMapping("/annual")
    public BookRecordService.Monthly annual(@RequestParam("year") int year) {
        AchievementController.validateYear(year);
        if (!auth.hasToken("token_Calendar") || !calendar.isInitialized())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        return records.annual(calendar.findAllBooks(), year);
    }

    @GetMapping("/monthly")
    public BookRecordService.Monthly monthly(@RequestParam(value = "year", required = false) Integer year,
                                             @RequestParam(value = "month", required = false) Integer month) {
        if ((year == null) != (month == null) || year != null && (year < 1 || year > 9999 || month < 1 || month > 12))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (!auth.hasToken("token_Calendar") || !calendar.isInitialized())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        return records.monthly(calendar.findAllBooks(), year == null ? null : YearMonth.of(year, month),
                LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }

    /**
     * タイトルで書籍を検索する
     *
     * @param title    書籍タイトル (部分一致)
     * @param readDate 読了日 (省略時は本日)
     * @return 書籍情報
     */
    @GetMapping
    public BookEntity search(
            @RequestParam String title,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate readDate)
            throws Exception {

        if (readDate != null) {
            return booksService.findByTitle(title, readDate);
        }
        return booksService.findByTitle(title);
    }
}
