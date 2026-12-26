package com.calpano.finsta.j2cl;

import com.calpano.finsta.Fsm;
import com.calpano.finsta.FsmDefinition;
import jsinterop.annotations.JsType;

/** Runs a machine through all it can do, and tells what happened. */
@JsType(namespace = "finsta")
public final class Showcase {

    private enum Door {
        Open, Closed, Locked, Broken
    }

    private enum Act {
        Close, Open, Lock, Unlock
    }

    private interface State {
    }

    private enum Room implements State {
        Outside, Inside
    }

    private enum Place implements State {
        Hall, Kitchen
    }

    private Showcase() {
    }

    public static String run() {
        StringBuilder out = new StringBuilder();
        boolean[] hasKey = {false};
        FsmDefinition<Door, Act> definition = FsmDefinition.<Door, Act>startingIn(Door.Open)
                .transition(Door.Open, Act.Close, Door.Closed)
                .transition(Door.Closed, Act.Open, Door.Open)
                .transition(Door.Closed, Act.Lock, Door.Locked, () -> hasKey[0])
                .transition(Door.Locked, Act.Unlock, Door.Closed)
                .transition(Door.Locked, Door.Broken)
                .build();
        out.append(definition.states()).append('\n').append(definition.transitions()).append('\n');

        Fsm<Door, Act> door = definition.start();
        door.onExit(Door.Open, t -> out.append("exit ").append(door).append('\n'));
        door.onEnter(Door.Closed, t -> out.append("enter ").append(door).append('\n'));
        door.onTransition(t -> out.append(t).append('\n'));
        refused(out, () -> door.fire(Act.Lock));
        door.fire(Act.Close);
        out.append(door.possibleEvents()).append(door.canFire(Act.Lock)).append(door.tryFire(Act.Lock)).append('\n');
        hasKey[0] = true;
        out.append(door.possibleEvents()).append(door.canGoTo(Door.Locked)).append('\n');
        door.fire(Act.Lock);
        door.goTo(Door.Broken);
        refused(out, () -> door.goTo(Door.Open));

        Fsm<String, String> strings = FsmDefinition.<String, String>startingIn("a").transition("a", "go", "b").build().start();
        strings.onEnter("b", t -> strings.goTo("a"));
        refused(out, () -> strings.goTo("x"));
        refused(out, () -> strings.fire("go"));
        out.append(strings).append('\n');
        nested(out);
        return out.toString();
    }

    private static void nested(StringBuilder out) {
        FsmDefinition<State, Act> definition = FsmDefinition.<State, Act>startingIn(Room.Outside)
                .nest(Room.Inside, Place.Hall, Place.Kitchen)
                .transition(Room.Outside, Act.Open, Room.Inside)
                .transition(Room.Inside, Act.Close, Room.Outside)
                .transition(Place.Hall, Act.Unlock, Place.Kitchen)
                .onAnyEvent(Place.Kitchen, Place.Hall)
                .fromAnyState(Act.Lock, Room.Outside)
                .build();
        out.append(definition.transitions()).append('\n');
        Fsm<State, Act> visitor = definition.start();
        for (State state : definition.states()) {
            visitor.onExit(state, c -> out.append('-').append(state).append(' '));
            visitor.onEnter(state, c -> out.append('+').append(state).append(' '));
        }
        visitor.onTransition(c -> out.append(c).append('\n'));
        Runnable remove = visitor.onEnter(Place.Hall, c -> visitor.post(Act.Unlock));
        visitor.fire(Act.Open);
        remove.run();
        String saved = visitor.save();
        out.append(saved).append(visitor.path()).append(visitor.possibleEvents()).append('\n');
        visitor.fire(Act.Lock);
        visitor.fire(Act.Lock);
        visitor.restore(saved);
        out.append(visitor).append(definition.resume(saved)).append('\n');
        refused(out, () -> visitor.restore("Inside"));
        ending(out);
    }

    private static void ending(StringBuilder out) {
        FsmDefinition<String, String> definition = FsmDefinition.<String, String>startingIn("wizard")
                .nest("wizard", "first \u00fc", "last__\"x\"").finalStates("last__\"x\"", "end")
                .transition("first \u00fc", "next", "last__\"x\"")
                .whenDone("wizard", "end")
                .state("lost")
                .build();
        out.append(definition.problems()).append('\n');
        Fsm<String, String> wizard = definition.start();
        String[] data = {"a=b\nc\\"};
        wizard.keepData("wizard", () -> data[0], text -> data[0] = text);
        String saved = wizard.save();
        out.append(saved).append('\n').append(wizard.toPlantUml());
        wizard.onTransition(c -> out.append(c).append('\n'));
        wizard.fire("next");
        out.append(wizard.isFinished()).append(wizard.possibleEvents()).append('\n');
        data[0] = "";
        out.append(wizard.restore(saved)).append(data[0]).append('\n');
    }

    private static void refused(StringBuilder out, Runnable action) {
        try {
            action.run();
            out.append("not refused\n");
        } catch (IllegalArgumentException | IllegalStateException e) {
            out.append(e.getMessage()).append('\n');
        }
    }

}
