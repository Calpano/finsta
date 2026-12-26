package com.calpano.finsta;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Nested states, wildcards, saving and restoring. */
class NestingTest {

    private interface State {
    }

    private enum Player implements State {
        Idle, Active, Off
    }

    private enum Mode implements State {
        Playing, Paused
    }

    private enum Speed implements State {
        Normal, Fast
    }

    private enum Act {
        Play, Pause, Stop, Faster, Restart, Kill, Unknown
    }

    private final FsmDefinition<State, Act> definition = FsmDefinition.<State, Act>startingIn(Player.Idle)
            .nest(Player.Active, Mode.Playing, Mode.Paused)
            .nest(Mode.Playing, Speed.Normal, Speed.Fast)
            .transition(Player.Idle, Act.Play, Player.Active)
            .transition(Player.Active, Act.Stop, Player.Idle)
            .transition(Player.Active, Act.Restart, Mode.Playing)
            .transition(Mode.Playing, Act.Pause, Mode.Paused)
            .transition(Mode.Paused, Act.Play, Mode.Playing)
            .transition(Speed.Normal, Act.Faster, Speed.Fast)
            .fromAnyState(Act.Kill, Player.Off)
            .build();
    private final Fsm<State, Act> fsm = definition.start();
    private final List<String> calls = new ArrayList<>();

    private void record() {
        for (State state : definition.states()) {
            fsm.onExit(state, c -> calls.add("-" + state));
            fsm.onEnter(state, c -> calls.add("+" + state));
        }
    }

    @Test
    void entersInitialChildren() {
        record();
        Change<State, Act> change = fsm.fire(Act.Play);
        assertThat(change.toString()).isEqualTo("Idle --Play--> Normal");
        assertThat(fsm.path()).containsExactly(Player.Active, Mode.Playing, Speed.Normal).inOrder();
        assertThat(calls).containsExactly("-Idle", "+Active", "+Playing", "+Normal").inOrder();
        assertThat(fsm.isIn(Player.Active)).isTrue();
        assertThat(fsm.isIn(Mode.Paused)).isFalse();
    }

    @Test
    void keepsSharedStates() {
        fsm.fire(Act.Play);
        record();
        fsm.fire(Act.Faster);
        assertThat(calls).containsExactly("-Normal", "+Fast").inOrder();
        calls.clear();
        fsm.fire(Act.Pause);
        assertThat(calls).containsExactly("-Fast", "-Playing", "+Paused").inOrder();
    }

    @Test
    void outerTransitionsApplyInside() {
        fsm.fire(Act.Play);
        record();
        assertThat(fsm.possibleEvents()).containsExactly(Act.Stop, Act.Restart, Act.Pause, Act.Faster, Act.Kill);
        fsm.fire(Act.Stop);
        assertThat(calls).containsExactly("-Normal", "-Playing", "-Active", "+Idle").inOrder();
    }

    @Test
    void theTargetIsAlwaysEntered() {
        fsm.fire(Act.Play);
        fsm.fire(Act.Faster);
        record();
        fsm.fire(Act.Restart);
        assertThat(calls).containsExactly("-Fast", "-Playing", "+Playing", "+Normal").inOrder();
    }

    @Test
    void fromAChildToItsParentReentersTheParent() {
        List<String> seen = new ArrayList<>();
        Fsm<String, String> small = FsmDefinition.<String, String>startingIn("p").nest("p", "a", "b")
                .transition("a", "next", "b").transition("b", "reset", "p").build().start();
        small.fire("next");
        small.onExit("p", c -> seen.add("-p"));
        small.onEnter("p", c -> seen.add("+p"));
        small.fire("reset");
        assertThat(small.state()).isEqualTo("a");
        assertThat(seen).containsExactly("-p", "+p").inOrder();
    }

    @Test
    void goesToStatesByOuterTransitions() {
        fsm.goTo(Player.Active);
        assertThat(fsm.state()).isEqualTo(Speed.Normal);
        assertThat(fsm.canGoTo(Mode.Paused)).isTrue();
        assertThat(fsm.canGoTo(Player.Off)).isTrue();
        fsm.goTo(Player.Idle);
        assertThat(fsm.canGoTo(Mode.Paused)).isFalse();
    }

    @Test
    void anInnerStateGoesFirstUnlessItsGuardIsFalse() {
        AtomicBoolean inner = new AtomicBoolean(true);
        FsmDefinition<String, String> d = FsmDefinition.<String, String>startingIn("p").nest("p", "a")
                .transition("p", "go", "outer").transition("a", "go", "inner", inner::get).build();
        assertThat(d.start().fire("go").to()).isEqualTo("inner");
        inner.set(false);
        assertThat(d.start().fire("go").to()).isEqualTo("outer");
    }

    @Test
    void anyStateReachesAllLevels() {
        for (State state : List.of(Player.Idle, Mode.Paused, Speed.Fast, Player.Off)) {
            assertThat(definition.startIn(state).fire(Act.Kill).to()).isEqualTo(Player.Off);
        }
    }

    @Test
    void ranksWildcards() {
        FsmDefinition<String, String> d = FsmDefinition.<String, String>startingIn("top")
                .nest("p", "in", "other")
                .onAnyEvent("top", "anyEvent").transition("top", "own", "named").fromAnyState("cancel", "canceled").fromAnyState("own", "canceled")
                .onAnyEvent("in", "anyEvent")
                .build();
        assertThat(d.start().fire("own").to()).isEqualTo("named");
        assertThat(d.start().fire("cancel").to()).isEqualTo("canceled");
        assertThat(d.start().fire("whatever").to()).isEqualTo("anyEvent");
        assertThat(d.startIn("in").fire("cancel").to()).isEqualTo("anyEvent");
        assertThat(d.startIn("other").fire("cancel").to()).isEqualTo("canceled");
        assertThat(d.startIn("other").canFire("whatever")).isFalse();
    }

    @Test
    void wildcardsCanHaveGuardsAndAreListed() {
        AtomicBoolean open = new AtomicBoolean(false);
        FsmDefinition<String, String> d = FsmDefinition.<String, String>startingIn("a")
                .onAnyEvent("a", "b", open::get).fromAnyState("go", "c", open::get).fromAnyState("d").build();
        assertThat(d.start().canFire("x")).isFalse();
        assertThat(d.start().canFire("go")).isFalse();
        open.set(true);
        assertThat(d.start().fire("x").to()).isEqualTo("b");
        assertThat(d.start().fire("go").to()).isEqualTo("c");
        assertThat(d.start().goTo("d").to()).isEqualTo("d");
        assertThat(d.transitions().toString()).isEqualTo("[a --*--> b, * --go--> c, * --> d]");
        assertThat(d.events()).containsExactly("go");
    }

    @Test
    void savesAndRestores() {
        fsm.fire(Act.Play);
        String saved = fsm.save();
        assertThat(saved).isEqualTo("Active/Playing/Normal");
        fsm.fire(Act.Stop);
        record();
        fsm.restore(saved);
        assertThat(fsm.state()).isEqualTo(Speed.Normal);
        assertThat(calls).isEmpty();
        fsm.fire(Act.Faster);
        assertThat(calls).containsExactly("-Normal", "+Fast").inOrder();
        assertThat(definition.resume(saved).state()).isEqualTo(Speed.Normal);
    }

    @Test
    void everyInnermostStateSurvivesSaving() {
        for (State state : definition.states()) {
            Fsm<State, Act> machine = definition.startIn(state);
            assertThat(definition.resume(machine.save()).path()).isEqualTo(machine.path());
        }
    }

    @Test
    void refusesToRestoreWhatItCannot() {
        assertThrows(IllegalArgumentException.class, () -> fsm.restore("Nonsense"));
        assertThrows(IllegalArgumentException.class, () -> fsm.restore("Active"));
        assertThat(fsm.state()).isEqualTo(Player.Idle);
        fsm.onEnter(Player.Active, c -> fsm.restore("Idle"));
        assertThrows(IllegalStateException.class, () -> fsm.fire(Act.Play));
        FsmDefinition<Object, String> twins = FsmDefinition.<Object, String>startingIn(1).state("1").build();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> twins.resume("1"));
        assertThat(e).hasMessageThat().contains("More than one");
    }

    @Test
    void tellsItsStructure() {
        assertThat(definition.parent(Speed.Fast)).hasValue(Mode.Playing);
        assertThat(definition.parent(Player.Active)).isEmpty();
        assertThat(definition.children(Player.Active)).containsExactly(Mode.Playing, Mode.Paused).inOrder();
        assertThat(definition.children(Speed.Fast)).isEmpty();
    }

    @Test
    void refusesWrongNesting() {
        FsmDefinition.Builder<String, String> builder = FsmDefinition.<String, String>startingIn("a").nest("a", "b");
        assertThrows(IllegalArgumentException.class, () -> builder.nest("a", "c"));
        assertThrows(IllegalArgumentException.class, () -> builder.nest("c", "b"));
        assertThrows(IllegalArgumentException.class, () -> builder.nest("b", "a"));
        assertThrows(IllegalArgumentException.class, () -> builder.nest("c", "c"));
        assertThrows(IllegalArgumentException.class, () -> builder.nest("c", "d", "d"));
        assertThat(builder.build().states()).containsExactly("a", "b");
    }

}
