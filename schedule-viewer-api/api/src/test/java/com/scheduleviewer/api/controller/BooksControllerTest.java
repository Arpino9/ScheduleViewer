package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.BookRecordService;
import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.books.BooksService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BooksControllerTest {
    private final GoogleAuthService auth = mock(GoogleAuthService.class);
    private final CalendarService calendar = mock(CalendarService.class);
    private final BooksService search = mock(BooksService.class);
    private final BooksController controller = new BooksController(search, calendar, auth, new BookRecordService());

    @Test void checksDateAndAuthenticationBeforeAccess() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(get("/api/books/monthly?month=12")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books/monthly?year=2026&month=0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books/monthly")).andExpect(status().isServiceUnavailable());
        verifyNoInteractions(calendar, search);
    }

    @Test void usesRecordedEditionAcrossYearBoundary() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        when(auth.hasToken("token_Calendar")).thenReturn(true);
        when(calendar.isInitialized()).thenReturn(true);
        var day = LocalDate.of(2026, 12, 31).atStartOfDay();
        var book = new CalendarEventsEntity("\uFEFF大晦日", day, day.plusDays(1),
                "【著者】作家\r\n【出版社】\r\n出版\r\n文庫 : 200頁\nISBN-10 : 123456789X\n"
                + "【本の概要】\n紹介\n【本の評価】4\n【サムネイル】cover.jpg");
        when(calendar.findAllBooks()).thenReturn(List.of(
                new CalendarEventsEntity("月初", day.minusDays(30), day.minusDays(29), "【出版社】"),
                book, new CalendarEventsEntity("元日", day.plusDays(1), day.plusDays(2), "【出版社】")));
        mvc.perform(get("/api/books/annual?year=2026")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_books").value(2));
        mvc.perform(get("/api/books/annual?year=2025")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_books").value(0));
        mvc.perform(get("/api/books/monthly")).andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(2027)).andExpect(jsonPath("$.month").value(1))
                .andExpect(jsonPath("$.total_books").value(1))
                .andExpect(jsonPath("$.books[0].publisher").value(""))
                .andExpect(jsonPath("$.books[0].author").value(""));
        mvc.perform(get("/api/books/monthly?year=2026&month=12")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_books").value(2))
                .andExpect(jsonPath("$.books[0].title").value("大晦日"))
                .andExpect(jsonPath("$.books[0].read_date").value("2026-12-31"))
                .andExpect(jsonPath("$.books[0].thumbnail_url").value("cover.jpg"))
                .andExpect(jsonPath("$.books[0].author").value("作家"))
                .andExpect(jsonPath("$.books[0].publisher").value("出版"))
                .andExpect(jsonPath("$.books[0].isbn10").value("123456789X"));
        mvc.perform(get("/api/books/monthly?year=2026&month=11")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_books").value(0)).andExpect(jsonPath("$.books").isEmpty());
        when(calendar.findByDate(day.toLocalDate())).thenReturn(List.of(book,
                new CalendarEventsEntity("予定", day, day.plusDays(1), "")));
        mvc.perform(get("/api/books/records?date=2026-12-31")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].caption").value("紹介"))
                .andExpect(jsonPath("$[0].type").value("文庫")).andExpect(jsonPath("$[0].isbn10").value("123456789X"));
        verifyNoInteractions(search);
    }
}
