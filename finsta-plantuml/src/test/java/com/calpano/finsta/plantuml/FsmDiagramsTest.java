package com.calpano.finsta.plantuml;

import com.calpano.finsta.Fsm;
import com.calpano.finsta.FsmDefinition;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.google.common.truth.Truth.assertThat;

class FsmDiagramsTest {

    private final FsmDefinition<String, String> definition = FsmDefinition.<String, String>startingIn("Idle")
            .nest("Active", "Playing", "Paused", "Ended")
            .finalStates("Ended", "Off")
            .transition("Idle", "play", "Active")
            .transition("Playing", "pause", "Paused", () -> true)
            .transition("Playing", "end", "Ended")
            .onAnyEvent("Paused", "Playing")
            .whenDone("Active", "Idle")
            .fromAnyState("kill", "Off")
            .build();

    @Test
    void drawsADefinition() {
        String svg = FsmDiagrams.svg(definition);
        assertThat(svg).contains("<svg");
        for (String text : new String[]{"Idle", "Active", "Playing", "Paused", "Ended", "Off", "any state", "any event", "done", "kill"}) {
            assertThat(svg).contains(">" + text + "<");
        }
        assertThat(svg.toLowerCase()).doesNotContain("#ffe0b2");
        assertThat(svg).doesNotContain("Syntax Error");
    }

    @Test
    void highlightsTheCurrentState() throws IOException {
        Fsm<String, String> fsm = definition.start();
        fsm.fire("play");
        String svg = FsmDiagrams.svg(fsm);
        assertThat(svg.toLowerCase()).contains("#ffe0b2");
        Files.writeString(Path.of("target/example.svg"), svg);
    }

    @Test
    void drawsNamesAsTheyAre() {
        String svg = FsmDiagrams.svg(FsmDefinition.<String, String>startingIn("a\"b").transition("a\"b", "* __x__ --y--", "<b>{c}\\n").build());
        assertThat(svg).doesNotContain("Syntax Error");
        assertThat(svg).contains("__x__");
        assertThat(svg).contains("--y--");
        assertThat(svg).contains("&lt;b>{c}\\n");
    }

}
