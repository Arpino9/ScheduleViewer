package com.scheduleviewer.infrastructure.annict;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class SyoboiCalendarService {
    private static final Logger log = LoggerFactory.getLogger(SyoboiCalendarService.class);
    private static final String URL = "https://cal.syoboi.jp/db.php?Command=ProgLookup&Fields=Count,StTime,Flag,Deleted&TID=";
    private final HttpClient client = HttpClient.newHttpClient();
    private record Schedule(Instant expires, Map<Integer, LocalDate> dates) {}
    private final LinkedHashMap<Integer, Schedule> cache = new LinkedHashMap<>(32, 0.75f, true);

    public LocalDate airDate(int tid, int episode) {
        if (tid <= 0 || episode <= 0) return null;
        synchronized (cache) {
            var entry = cache.get(tid);
            if (entry != null && entry.expires().isAfter(Instant.now())) {
                return entry.dates().get(episode);
            }
        }
        try {
            var request = HttpRequest.newBuilder(URI.create(URL + tid))
                    .timeout(Duration.ofSeconds(4)).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("放送日取得失敗 TID={} HTTP {}", tid, response.statusCode());
                return null;
            }
            var dates = parseDates(response.body());
            synchronized (cache) {
                cache.put(tid, new Schedule(Instant.now().plus(Duration.ofHours(6)), dates));
                if (cache.size() > 256) cache.pollFirstEntry();
            }
            return dates.get(episode);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("放送日取得失敗 TID={}", tid, e);
        }
        return null;
    }

    static Map<Integer, LocalDate> parseDates(String xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        var items = doc.getElementsByTagName("ProgItem");
        Map<Integer, LocalDate> dates = new HashMap<>();
        for (int i = 0; i < items.getLength(); i++) {
            var item = (Element) items.item(i);
            String count = field(item, "Count");
            String start = field(item, "StTime");
            if (!count.matches("[0-9]{1,6}") || start.length() < 10
                    || !"0".equals(field(item, "Deleted"))) continue;
            // 再放送を除き、各局の開始日時（日本時間）のうち最も早い日を採用する。
            if ((Integer.parseInt(field(item, "Flag")) & 8) != 0) continue;
            dates.merge(Integer.parseInt(count), LocalDate.parse(start.substring(0, 10)),
                    (a, b) -> a.isBefore(b) ? a : b);
        }
        return dates;
    }

    private static String field(Element item, String name) {
        var node = item.getElementsByTagName(name).item(0);
        return node == null ? "" : node.getTextContent();
    }
}
