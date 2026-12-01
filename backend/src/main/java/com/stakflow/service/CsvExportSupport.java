package com.stakflow.service;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CsvExportSupport {

    public String toCsv(List<String> headers, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder();
        appendRow(sb, headers);
        for (List<Object> row : rows) {
            appendRow(sb, row);
        }
        return sb.toString();
    }

    private void appendRow(StringBuilder sb, List<?> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(formatCell(values.get(i)));
        }
        sb.append("\r\n");
    }

    public String formatCell(Object rawValue) {
        if (rawValue == null) {
            return "";
        }
        String text = String.valueOf(rawValue);
        String sanitized = neutralizeFormula(text);
        String escaped = sanitized.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private String neutralizeFormula(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }
}
