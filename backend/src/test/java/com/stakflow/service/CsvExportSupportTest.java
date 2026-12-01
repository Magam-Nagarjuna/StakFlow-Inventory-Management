package com.stakflow.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class CsvExportSupportTest {

    private final CsvExportSupport csvExportSupport = new CsvExportSupport();

    @Test
    void neutralizesSpreadsheetFormulasAndEscapesQuotes() {
        String csv = csvExportSupport.toCsv(
                List.of("Name", "Formula", "Quote"),
                List.of(
                        List.of("=CMD|'/C calc'!A0", "+SUM(A1:A2)", "He said \"Hi\""),
                        List.of("-1+1", "@HYPERLINK(\"http://x\")", "Normal")
                )
        );

        assertThat(csv).contains("\"'=CMD|'/C calc'!A0\"");
        assertThat(csv).contains("\"'+SUM(A1:A2)\"");
        assertThat(csv).contains("\"'-1+1\"");
        assertThat(csv).contains("\"'@HYPERLINK(\"\"http://x\"\")\"");
        assertThat(csv).contains("\"He said \"\"Hi\"\"\"");
    }
}
