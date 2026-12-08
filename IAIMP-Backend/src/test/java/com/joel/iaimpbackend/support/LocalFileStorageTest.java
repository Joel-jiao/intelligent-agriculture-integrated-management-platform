package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 本地文件存储：路径穿越拒绝、扩展名白名单与按月分目录。 */
class LocalFileStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void rejectsPathsOutsideRoot() {
        FileStorageService storage = new FileStorageService(tempDir);

        assertThatThrownBy(() -> storage.resolve("../escape.txt"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> storage.resolve(tempDir.resolveSibling("outside.txt").toString()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void storesWithSanitizedExtensionUnderMonthFolder() throws Exception {
        FileStorageService storage = new FileStorageService(tempDir);
        String monthDir = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy/MM"));

        String pdf = storage.store("F-01", "报告.PDF",
                new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)));
        assertThat(pdf).isEqualTo(monthDir + "/F-01.pdf");
        Path stored = storage.resolve(pdf);
        assertThat(Files.exists(stored)).isTrue();
        assertThat(Files.readString(stored)).isEqualTo("hello");

        String noExtension = storage.store("F-02", "noext",
                new ByteArrayInputStream(new byte[]{1}));
        assertThat(noExtension).isEqualTo(monthDir + "/F-02.bin");

        String tooLong = storage.store("F-03", "a.abcdefghijk",
                new ByteArrayInputStream(new byte[]{1}));
        assertThat(tooLong).isEqualTo(monthDir + "/F-03.bin");
    }
}
