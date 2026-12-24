package com.medusa.modules.reports.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class CsvTest {

    @Test
    void writesCellsThatSpreadsheetsReadAsData() {
        String csv = new Csv()
                .row(Arrays.asList("Code", "Name"))
                .row(Arrays.asList("A,1", "Say \"hi\"", null, new BigDecimal("-2.50"), 3L, "=SUM(A1:A9)", "@cmd", "-x",
                        "+1", "line\nbreak"))
                .toString();

        assertThat(csv).isEqualTo("\uFEFFCode,Name\r\n"
                + "\"A,1\",\"Say \"\"hi\"\"\",,-2.50,3,'=SUM(A1:A9),'@cmd,'-x,'+1,\"line\nbreak\"\r\n");
    }
}
