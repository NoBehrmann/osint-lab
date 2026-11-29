package com.osintlab.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CsvTest {

    @Test
    void parsesQuotedFields() {
        assertThat(Csv.parseLine("a,\"b,c\",\"d\"\"e\",")).containsExactly("a", "b,c", "d\"e", "");
    }

    @Test
    void readsHeaderRowsAndSkipsBomAndBlankLines(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("report.csv");
        Files.writeString(file, "\uFEFFname,title\nJane Doe,\"Engineer, Security\"\n\nJohn\n", StandardCharsets.UTF_8);

        List<Map<String, String>> rows = Csv.readWithHeader(file);

        assertThat(rows).containsExactly(
                Map.of("name", "Jane Doe", "title", "Engineer, Security"),
                Map.of("name", "John", "title", ""));
    }
}
