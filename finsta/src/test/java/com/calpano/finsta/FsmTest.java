package com.calpano.finsta;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FsmTest {

    private enum Door {
        Open, Closed, Locked, Broken
    }

    private enum Act {
        Close, Open, Lock, Unlock
    }

    private final AtomicBoolean hasKey = new AtomicBoolean(true);
    private final FsmDefinition<Door, Act> definition = FsmDefinition.<Door, Act>startingIn(Door.Open)
            .transition(Door.Open, Act.Close, Door.Closed)
            .transition(Door.Closed, Act.Open, Door.Open)
            .transition(Door.Closed, Act.Lock, Door.Locked, hasKey::get)
            .transition(Door.Locked, Act.Unlock, Door.Closed, hasKey::get)
            .transition(Door.Locked, Door.Broken)
            .build();
    private final Fsm<Door, Act> door = definition.start();

    @Test
    void firesEvents() {
        Change<Door, Act> taken = door.fire(Act.Close);
        assertThat(taken.from()).isEqualTo(Door.Open);
        assertThat(taken.event()).hasValue(Act.Close);
        assertThat(taken.to()).isEqualTo(Door.Closed);
        assertThat(door.state()).isEqualTo(Door.Closed);
    }

    @Test
    void refusesImpossibleEvents() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> door.fire(Act.Lock));
        assertThat(e).hasMessageThat().isEqualTo("Event [Lock] is not possible in [Open].");
        assertThat(door.canFire(Act.Lock)).isFalse();
        assertThat(door.tryFire(Act.Lock)).isFalse();
        assertThat(door.state()).isEqualTo(Door.Open);
        assertThat(door.tryFire(Act.Close)).isTrue();
        assertThat(door.state()).isEqualTo(Door.Closed);
    }

    @Test
    void asksGuards() {
        door.fire(Act.Close);
        assertThat(door.possibleEvents()).containsExactly(Act.Open, Act.Lock);
        hasKey.set(false);
        assertThat(door.possibleEvents()).containsExactly(Act.Open);
        assertThat(door.canFire(Act.Lock)).isFalse();
        assertThat(door.canGoTo(Door.Locked)).isFalse();
        assertThrows(IllegalStateException.class, () -> door.goTo(Door.Locked));
    }

    @Test
    void takesTheFirstTransitionWithATrueGuard() {
        AtomicBoolean first = new AtomicBoolean(false);
        FsmDefinition<String, String> choice = FsmDefinition.<String, String>startingIn("start")
                .transition("start", "go", "a", first::get)
                .transition("start", "go", "b")
                .build();
        assertThat(choice.start().fire("go").to()).isEqualTo("b");
        first.set(true);
        assertThat(choice.start().fire("go").to()).isEqualTo("a");
    }

    @Test
    void goesToStates() {
        Change<Door, Act> change = door.goTo(Door.Closed);
        assertThat(change.event()).isEmpty();
        assertThat(change.transition().event()).hasValue(Act.Close);
        door.goTo(Door.Locked);
        assertThat(door.canGoTo(Door.Broken)).isTrue();
        assertThat(door.possibleEvents()).containsExactly(Act.Unlock);
        assertThat(door.goTo(Door.Broken).from()).isEqualTo(Door.Locked);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> door.goTo(Door.Open));
        assertThat(e).hasMessageThat().isEqualTo("State [Open] is not possible from [Broken].");
    }

    @Test
    void refusesUndefinedStates() {
        FsmDefinition<String, String> one = FsmDefinition.<String, String>startingIn("a").build();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> one.start().goTo("x"));
        assertThat(e).hasMessageThat().isEqualTo("State [x] has not been defined.");
        assertThrows(IllegalArgumentException.class, () -> one.startIn("x"));
        assertThrows(IllegalArgumentException.class, () -> one.start().canGoTo("x"));
        assertThrows(IllegalArgumentException.class, () -> one.start().onEnter("x", t -> {}));
    }

    @Test
    void callsListenersInOrder() {
        List<String> calls = new ArrayList<>();
        door.onTransition(t -> calls.add("transition " + t + " in " + door.state()));
        door.onEnter(Door.Closed, t -> calls.add("enter in " + door.state()));
        door.onExit(Door.Open, t -> calls.add("exit in " + door.state()));
        door.onEnter(Door.Open, t -> calls.add("not called"));
        door.fire(Act.Close);
        assertThat(calls).containsExactly("exit in Open", "enter in Closed", "transition Open --Close--> Closed in Closed").inOrder();
    }

    @Test
    void aSelfTransitionExitsAndEnters() {
        List<String> calls = new ArrayList<>();
        Fsm<String, String> fsm = FsmDefinition.<String, String>startingIn("a").transition("a", "again", "a").build().start();
        fsm.onExit("a", t -> calls.add("exit"));
        fsm.onEnter("a", t -> calls.add("enter"));
        fsm.fire("again");
        assertThat(calls).containsExactly("exit", "enter").inOrder();
    }

    @Test
    void refusesChangesFromListeners() {
        door.onEnter(Door.Closed, t -> door.fire(Act.Open));
        assertThrows(IllegalStateException.class, () -> door.fire(Act.Close));
        assertThat(door.state()).isEqualTo(Door.Closed);
        door.fire(Act.Open);
        assertThat(door.state()).isEqualTo(Door.Open);
    }

    @Test
    void staysIfAnExitListenerThrows() {
        door.onExit(Door.Open, t -> {
            throw new UnsupportedOperationException();
        });
        assertThrows(UnsupportedOperationException.class, () -> door.fire(Act.Close));
        assertThat(door.state()).isEqualTo(Door.Open);
    }

    @Test
    void machinesShareADefinition() {
        Fsm<Door, Act> other = definition.startIn(Door.Locked);
        door.fire(Act.Close);
        assertThat(other.state()).isEqualTo(Door.Locked);
        assertThat(other.definition()).isSameInstanceAs(door.definition());
    }

    @Test
    void listsStatesAndTransitions() {
        assertThat(definition.initial()).isEqualTo(Door.Open);
        assertThat(definition.states()).containsExactly(Door.Open, Door.Closed, Door.Locked, Door.Broken).inOrder();
        assertThat(definition.transitions().stream().map(Transition::toString).toList()).containsExactly(
                "Open --Close--> Closed", "Closed --Open--> Open", "Closed --Lock--> Locked", "Locked --Unlock--> Closed",
                "Locked --> Broken").inOrder();
        assertThat(definition.transitionsFrom(Door.Broken)).isEmpty();
        assertThat(definition.transitionsFrom(Door.Closed).get(1).isGuarded()).isTrue();
        assertThrows(UnsupportedOperationException.class, () -> definition.states().clear());
        assertThrows(UnsupportedOperationException.class, () -> definition.transitionsFrom(Door.Open).clear());
    }

    @Test
    void refusesTransitionsThatAreNeverTaken() {
        FsmDefinition.Builder<String, String> builder = FsmDefinition.<String, String>startingIn("a")
                .transition("a", "go", "b")
                .transition("a", "c");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> builder.transition("a", "go", "c"));
        assertThat(e).hasMessageThat().isEqualTo("Transition [a --go--> c] can never be taken, because of [a --go--> b].");
        assertThrows(IllegalArgumentException.class, () -> builder.transition("a", "c"));
        builder.transition("a", "b");
    }

    @Test
    void buildingFurtherDoesNotChangeWhatWasBuilt() {
        FsmDefinition.Builder<String, String> builder = FsmDefinition.startingIn("a");
        FsmDefinition<String, String> built = builder.build();
        builder.transition("a", "go", "b");
        assertThat(built.states()).containsExactly("a");
        assertThat(built.transitions()).isEmpty();
    }

    @Test
    void postedEventsRunAfterTheChange() {
        List<String> calls = new ArrayList<>();
        door.onEnter(Door.Closed, t -> {
            door.post(Act.Lock);
            door.post(Act.Close);
        });
        door.onTransition(t -> calls.add(t.toString()));
        assertThat(door.fire(Act.Close).to()).isEqualTo(Door.Closed);
        assertThat(door.state()).isEqualTo(Door.Locked);
        assertThat(calls).containsExactly("Open --Close--> Closed", "Closed --Lock--> Locked").inOrder();
        door.post(Act.Close);
        assertThat(door.state()).isEqualTo(Door.Locked);
    }

    @Test
    void dropsPostedEventsIfAListenerThrows() {
        Runnable remove = door.onEnter(Door.Closed, t -> {
            door.post(Act.Lock);
            throw new UnsupportedOperationException();
        });
        assertThrows(UnsupportedOperationException.class, () -> door.fire(Act.Close));
        remove.run();
        door.fire(Act.Open);
        door.fire(Act.Close);
        assertThat(door.state()).isEqualTo(Door.Closed);
    }

    @Test
    void removesOneListener() {
        List<String> calls = new ArrayList<>();
        Consumer<Change<Door, Act>> listener = t -> calls.add("x");
        Runnable remove = door.onTransition(listener);
        door.onTransition(listener);
        remove.run();
        remove.run();
        door.fire(Act.Close);
        assertThat(calls).containsExactly("x");
    }

}
