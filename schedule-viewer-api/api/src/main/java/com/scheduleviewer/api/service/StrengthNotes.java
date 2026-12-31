package com.scheduleviewer.api.service;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

final class StrengthNotes {
    static final List<String> HOME = List.of("腕立て伏せ", "プランク", "スクワット", "ダンベル");
    private static final String WEIGHT = "(\\d{1,6}(?:\\.\\d{1,4})?)\\s*kg";
    private static final Pattern SET = Pattern.compile(
            "(?i)(?:" + WEIGHT + "\\s*[×x*]?\\s*)?(\\d{1,5})\\s*回(?:\\s*[×x*]\\s*(\\d{1,3})\\s*セット)?");
    private static final Pattern LABEL = Pattern.compile(
            "(?i)^(.*?)\\s*(?:\\(\\s*" + WEIGHT + "\\s*\\)|" + WEIGHT + ")\\s*[×x*]?$");

    record Load(long reps, BigDecimal kg) {
        Load plus(Load other) {
            return new Load(reps + other.reps, kg.add(other.kg));
        }
    }

    // 同じセッション内の複数セットは重量ごとに計算してから種目単位にまとめる。
    static Map<String, Load> parse(String displayName, String notes) {
        var result = new LinkedHashMap<String, Load>();
        String name = "";
        BigDecimal weight = BigDecimal.ZERO;
        // Google Health の表示名に宅トレ種目、Notes に回数だけを入れた場合も扱う。
        String title = Normalizer.normalize(Objects.toString(displayName, ""), Normalizer.Form.NFKC).strip();
        var titleWeight = LABEL.matcher(title);
        if (HOME.contains(titleWeight.matches() ? titleWeight.group(1).strip() : title))
            notes = title + "\n" + notes;
        for (String line : Normalizer.normalize(notes, Normalizer.Form.NFKC).split("(?i)<br\\s*/?>|\\R|、|,|/")) {
            line = line.strip().replaceFirst("^[・#]?\\d++(?![.\\d]*\\s*(?i:kg|回))[.:)\\s-]*", "");
            var match = SET.matcher(line);
            boolean hasReps = match.find();
            String prefix = line.substring(0, hasReps ? match.start() : line.length()).strip().replaceFirst("[:\\s]+$", "");
            if (!prefix.isBlank()) {
                var label = LABEL.matcher(prefix);
                if (label.matches()) {
                    if (!label.group(1).isBlank()) name = label.group(1).strip();
                    weight = new BigDecimal(label.group(2) != null ? label.group(2) : label.group(3));
                } else {
                    name = prefix;
                    weight = BigDecimal.ZERO;
                }
            }
            if (!hasReps || name.isBlank()) continue;
            do {
                if (match.group(1) != null) weight = new BigDecimal(match.group(1));
                int sets = match.group(3) == null ? 1 : Integer.parseInt(match.group(3));
                long reps = Long.parseLong(match.group(2)) * sets;
                if (reps > 0) result.merge(name, new Load(reps, weight.multiply(BigDecimal.valueOf(reps))), Load::plus);
            } while (match.find());
        }
        return result;
    }
}
