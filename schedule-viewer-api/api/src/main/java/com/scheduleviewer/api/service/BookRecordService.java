package com.scheduleviewer.api.service;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.scheduleviewer.domain.entity.BookEntity;
import com.scheduleviewer.domain.entity.CalendarEventsEntity;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class BookRecordService {
    private static final Pattern SECTION = Pattern.compile("^【([^】]+)】(.*)");
    private static final Pattern TYPE = Pattern.compile("コミック|文庫|単行本|新書|大型本|電子書籍|ペーパーバック");

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Monthly(int year, int month, int totalBooks, List<Reading> books) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Reading(String title, String thumbnailUrl, String author, String publisher,
                          @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate readDate,
                          String isbn10, String isbn13) {
        Reading(BookEntity book) {
            this(book.getTitle(), book.getThumbnail(), book.getAuthor(), book.getPublisher(),
                    book.getReadDate(), book.getIsbn10(), book.getIsbn13());
        }
    }

    public Monthly monthly(List<CalendarEventsEntity> books, YearMonth requested, LocalDate today) {
        var month = requested != null ? requested : books.stream()
                .map(event -> YearMonth.from(event.getStartDate()))
                .max(Comparator.naturalOrder()).orElse(YearMonth.from(today));
        var rows = books.stream()
                .filter(event -> month.equals(YearMonth.from(event.getStartDate())))
                .sorted(Comparator.comparing(CalendarEventsEntity::getStartDate).reversed())
                .map(event -> new Reading(parse(event))).toList();
        return new Monthly(month.getYear(), month.getMonthValue(), rows.size(), rows);
    }

    public Monthly annual(List<CalendarEventsEntity> books, int year) {
        var rows = books.stream().filter(event -> event.getStartDate().getYear() == year)
                .sorted(Comparator.comparing(CalendarEventsEntity::getStartDate).reversed())
                .map(event -> new Reading(parse(event))).toList();
        return new Monthly(year, 0, rows.size(), rows);
    }

    // 日別・月別とも記録時の書誌情報を使い、同名の別の巻を検索で拾わないようにする。
    public BookEntity parse(CalendarEventsEntity event) {
        var fields = new HashMap<String, String>();
        String section = "";
        var value = new StringBuilder();
        for (String line : event.getDescription().lines().toList()) {
            var header = SECTION.matcher(line);
            if (header.matches() && (!section.equals("本の概要") || header.group(1).equals("本の評価")
                    || header.group(1).equals("サムネイル"))) {
                fields.put(section, value.toString().strip());
                section = header.group(1).strip();
                value.setLength(0);
                value.append(header.group(2).strip());
                continue;
            }
            int separator = line.indexOf(" : ");
            if (separator >= 0 && !section.equals("本の概要")) {
                String key = line.substring(0, separator).strip();
                if (key.equals("発売日") || key.equals("ISBN-10") || key.equals("ISBN-13")) {
                    fields.put(key, line.substring(separator + 3).strip());
                    continue;
                }
                if (TYPE.matcher(key).find()) {
                    fields.put("本の種類", key);
                    continue;
                }
            }
            value.append('\n').append(line);
        }
        fields.put(section, value.toString().strip());
        String title = event.getTitle().replaceFirst("^\uFEFF+", "").replace("ï»¿", "");
        return new BookEntity(title, event.getStartDate().toLocalDate(),
                fields.getOrDefault("著者", ""), fields.getOrDefault("出版社", ""),
                fields.getOrDefault("発売日", ""), fields.getOrDefault("本の種類", ""),
                fields.getOrDefault("ISBN-10", ""), fields.getOrDefault("ISBN-13", ""),
                fields.getOrDefault("本の概要", ""), fields.getOrDefault("サムネイル", ""),
                fields.getOrDefault("本の評価", ""));
    }
}
