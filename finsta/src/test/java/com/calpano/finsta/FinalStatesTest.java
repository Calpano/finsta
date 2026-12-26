package com.calpano.finsta;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FinalStatesTest {

    private static FsmDefinition.Builder<String, String> wizard() {
        return FsmDefinition.<String, String>startingIn("wizard")
                .nest("wizard", "name", "mail", "complete").finalStates("complete")
                .transition("name", "next", "mail").transition("mail", "next", "complete");
    }

    @Test
    void goesOnWhenDone() {
        List<String> changes = new ArrayList<>();
        Fsm<String, String> fsm = wizard().whenDone("wizard", "home").transition("home", "next", "other").build().start();
        fsm.onTransition(c -> changes.add(c.toString()));
        fsm.onEnter("complete", c -> fsm.post("next"));
        fsm.fire("next");
        assertThat(fsm.fire("next").to()).isEqualTo("complete");
        assertThat(changes).containsExactly("name --next--> mail", "mail --next--> complete", "complete --> home", "home --next--> other").inOrder();
    }

    @Test
    void endsOfSeveralLevelsFollowEachOther() {
        Fsm<String, String> fsm = wizard().nest("setup", "wizard", "ready").finalStates("ready", "end")
                .whenDone("wizard", "ready").whenDone("setup", "end").build().startIn("mail");
        fsm.fire("next");
        assertThat(fsm.state()).isEqualTo("end");
        assertThat(fsm.isFinished()).isTrue();
    }

    @Test
    void asksGuardsWhenDone() {
        AtomicBoolean ok = new AtomicBoolean(false);
        FsmDefinition<String, String> d = wizard().whenDone("wizard", "good", ok::get).whenDone("wizard", "bad").build();
        Fsm<String, String> fsm = d.startIn("mail");
        fsm.fire("next");
        assertThat(fsm.state()).isEqualTo("bad");
        ok.set(true);
        Fsm<String, String> other = d.startIn("mail");
        other.fire("next");
        assertThat(other.state()).isEqualTo("good");
    }

    @Test
    void withoutWhenDoneTheOuterTransitionsStillApply() {
        Fsm<String, String> fsm = wizard().transition("wizard", "close", "home").build().startIn("mail");
        fsm.fire("next");
        assertThat(fsm.state()).isEqualTo("complete");
        assertThat(fsm.isFinished()).isFalse();
        fsm.fire("close");
        assertThat(fsm.state()).isEqualTo("home");
    }

    @Test
    void nothingIsPossibleAfterTheEnd() {
        Fsm<String, String> fsm = FsmDefinition.<String, String>startingIn("a").finalStates("end")
                .transition("a", "go", "end").fromAnyState("reset", "a").build().start();
        assertThat(fsm.isFinished()).isFalse();
        fsm.fire("go");
        assertThat(fsm.isFinished()).isTrue();
        assertThat(fsm.possibleEvents()).isEmpty();
        assertThat(fsm.canGoTo("a")).isFalse();
        assertThrows(IllegalStateException.class, () -> fsm.fire("reset"));
    }

    @Test
    void goToDoesNotPretendToBeDone() {
        assertThat(wizard().whenDone("wizard", "home").build().start().canGoTo("home")).isFalse();
    }

    @Test
    void finalStatesHaveNothingToGoOn() {
        FsmDefinition.Builder<String, String> builder = wizard();
        assertThrows(IllegalArgumentException.class, () -> builder.finalStates("name"));
        assertThrows(IllegalArgumentException.class, () -> builder.finalStates("wizard"));
        assertThrows(IllegalArgumentException.class, () -> builder.transition("complete", "x", "name"));
        assertThrows(IllegalArgumentException.class, () -> builder.nest("complete", "x"));
    }

    @Test
    void findsNoProblems() {
        assertThat(wizard().whenDone("wizard", "end").finalStates("end").build().problems()).isEmpty();
    }

    @Test
    void findsProblems() {
        FsmDefinition<String, String> d = FsmDefinition.<String, String>startingIn("a")
                .nest("lost", "lostChild")
                .nest("p", "x", "never")
                .transition("a", "go", "p")
                .transition("a", "stop", "stuck")
                .transition("stuck", "again", "stuck")
                .transition("lost", "go", "a")
                .transition("p", "back", "a")
                .whenDone("p", "a")
                .build();
        assertThat(d.problems()).containsExactly(
                new Problem<>(Problem.Kind.UNREACHABLE, "lost"),
                new Problem<>(Problem.Kind.NEVER_DONE, "p"),
                new Problem<>(Problem.Kind.UNREACHABLE, "never"),
                new Problem<>(Problem.Kind.DEAD_END, "stuck"));
        assertThat(d.problems().toString()).contains("State [stuck] is a dead end, but not final.");
    }

    @Test
    void aFinalStateIsADeadEndIfNothingFollowsWhatItEnds() {
        assertThat(wizard().build().problems()).containsExactly(new Problem<>(Problem.Kind.DEAD_END, "complete"));
    }

    @Test
    void writesPlantUml() {
        FsmDefinition<String, String> d = wizard().whenDone("wizard", "home").fromAnyState("kill", "home", () -> true).onAnyEvent("home", "wizard").build();
        assertThat(d.startIn("mail").toPlantUml()).isEqualTo("""
                @startuml
                hide empty description
                state "wizard" as s0 {
                  state "name" as s1
                  state "mail" as s2 #ffe0b2;line:e65100
                  state "complete" as s3
                  s3 --> [*]
                  [*] --> s1
                }
                state "home" as s4
                state "any state" as any #line.dashed
                [*] --> s0
                s0 --> s4 : done
                s1 --> s2 : next
                s2 --> s3 : next
                s4 --> s0 : any event
                any --> s4 : kill [guarded]
                @enduml
                """);
        assertThat(d.toPlantUml()).doesNotContain("#ffe0b2");
    }

    @Test
    void keepsDataOfActiveStates() {
        FsmDefinition<String, String> d = wizard().state("a=b\\c").build();
        Fsm<String, String> fsm = d.start();
        String[] kept = {"outer", "x=1\ny\\n", "not saved"};
        fsm.keepData("wizard", () -> kept[0], text -> kept[0] = text);
        Runnable end = fsm.keepData("name", () -> kept[1], text -> kept[1] = text);
        fsm.keepData("mail", () -> kept[2], text -> kept[2] = text);
        String saved = fsm.save();
        assertThat(saved).isEqualTo("wizard/name\nwizard=outer\nwizard/name=x=1\\ny\\\\n");
        fsm.fire("next");
        kept[0] = kept[1] = kept[2] = "changed";
        fsm.restore(saved);
        assertThat(fsm.state()).isEqualTo("name");
        assertThat(kept).asList().containsExactly("outer", "x=1\ny\\n", "changed").inOrder();

        assertThrows(IllegalStateException.class, () -> fsm.keepData("name", () -> null, text -> {}));
        end.run();
        fsm.fire("next");
        assertThrows(IllegalArgumentException.class, () -> fsm.restore(saved));
        assertThat(fsm.state()).isEqualTo("mail");
        assertThat(kept[0]).isEqualTo("outer");
        assertThrows(IllegalArgumentException.class, () -> d.resume(saved));
        assertThrows(IllegalArgumentException.class, () -> fsm.restore("wizard/name\nbroken"));
    }

    @Test
    void savesOddNamesAndNoData() {
        FsmDefinition<String, String> d = FsmDefinition.<String, String>startingIn("a=b\\c\nd").build();
        Fsm<String, String> fsm = d.start();
        assertThat(d.resume(fsm.save()).state()).isEqualTo("a=b\\c\nd");
        String[] data = {null};
        fsm.keepData("a=b\\c\nd", () -> data[0], text -> data[0] = text);
        assertThat(d.resume(fsm.save()).state()).isEqualTo("a=b\\c\nd");
        data[0] = "";
        String saved = fsm.save();
        data[0] = "changed";
        fsm.restore(saved);
        assertThat(data[0]).isEmpty();
    }

}
