package com.scheduleviewer.infrastructure.annict;

import com.scheduleviewer.infrastructure.google.spreadsheet.SpreadsheetService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnimeAirDateTest {
    @Test
    void selectsEarliestLocalDatePerEpisodeAndSkipsRerunsAndDeletedEntries() throws Exception {
        var dates = SyoboiCalendarService.parseDates("""
                <ProgLookupResponse><ProgItems>
                  <ProgItem><Count>9</Count><StTime>2012-04-01 01:00:00</StTime><Flag>0</Flag><Deleted>0</Deleted></ProgItem>
                  <ProgItem><Count>9</Count><StTime>2012-03-02 01:25:00</StTime><Flag>0</Flag><Deleted>0</Deleted></ProgItem>
                  <ProgItem><Count>9</Count><StTime>2012-02-25 01:25:00</StTime><Flag>0</Flag><Deleted>1</Deleted></ProgItem>
                  <ProgItem><Count>1</Count><StTime>2012-01-06 01:45:00</StTime><Flag>2</Flag><Deleted>0</Deleted></ProgItem>
                  <ProgItem><Count>2</Count><StTime>2012-10-15 12:30:00</StTime><Flag>8</Flag><Deleted>0</Deleted></ProgItem>
                  <ProgItem><Count></Count><StTime>2012-01-01 12:30:00</StTime><Flag>0</Flag><Deleted>0</Deleted></ProgItem>
                </ProgItems></ProgLookupResponse>
                """);
        assertEquals(Map.of(1, LocalDate.of(2012, 1, 6), 9, LocalDate.of(2012, 3, 2)), dates);
    }

    @Test
    void looksUpOnlyTheRequestedSeriesAndEpisode() throws Exception {
        var calendar = mock(SyoboiCalendarService.class);
        when(calendar.airDate(2372, 9)).thenReturn(LocalDate.of(2012, 3, 2));
        var service = new AnnictService(null, mock(SpreadsheetService.class), calendar);
        String response = """
                {"data":{"searchWorks":{"nodes":[
                    {"title":"キルミーベイベー OVA","syobocalTid":111},
                    {"title":"キルミーベイベー","syobocalTid":2372}
                ]}}}
                """;
        var results = service.parseResponse(response, "キルミーベイベー", 9);
        assertNull(results.getFirst().getAirDate());
        assertEquals("2012-03-02", results.getLast().getAirDate());
        assertNull(service.parseResponse(response, "キルミーベイベー", null).getLast().getAirDate());
        verify(calendar).airDate(2372, 9);
        verifyNoMoreInteractions(calendar);
    }
}
