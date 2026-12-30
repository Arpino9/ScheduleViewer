package com.scheduleviewer.api.controller;

import com.scheduleviewer.api.service.SteamRecords;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import com.scheduleviewer.infrastructure.google.calendar.CalendarService;
import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;

@RestController
@RequestMapping("/api/steam")
public record SteamController(CalendarService calendar, SpreadsheetService sheets, GoogleAuthService auth) {
    @GetMapping("/annual")
    public SteamRecords.Monthly annual(@RequestParam("year") int year) {
        AchievementController.validateYear(year);
        return records().report(null, year, false);
    }

    private SteamRecords records() {
        if (!auth.hasToken("token_Sheets") || !auth.hasToken("token_Calendar") || !calendar.isInitialized())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        return new SteamRecords(calendar, sheets);
    }

    @GetMapping("/monthly")
    public SteamRecords.Monthly monthly(@RequestParam(value = "year", required = false) Integer year,
                           @RequestParam(value = "month", required = false) Integer month) {
        if ((year == null) != (month == null) || year != null && (year < 1 || year > 9999 || month < 1 || month > 12))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return records().report(year == null ? null : YearMonth.of(year, month), null, true);
    }
}
