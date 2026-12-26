package com.calpano.finsta.j2cl;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.google.common.truth.Truth.assertThat;

/** Writes what happens on the JVM, which {@code showcase.test.js} compares with the JavaScript's. */
class ShowcaseTest {

    @Test
    void writesTheJvmOutput() throws IOException {
        String output = Showcase.run();
        assertThat(output).contains("Closed --Lock--> Locked");
        assertThat(output).doesNotContain("not refused");
        Files.writeString(Path.of("target/showcase-jvm.txt"), output);
    }

}
