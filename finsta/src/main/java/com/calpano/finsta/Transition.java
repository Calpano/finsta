package com.calpano.finsta;

import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/** A rule of a {@link FsmDefinition}: from where, on what, and to where. */
public final class Transition<S, E> {

    /** What the rule reacts to, besides {@link Fsm#goTo}, which works with all but DONE. */
    enum Trigger {
        EVENT, ANY_EVENT, DONE, NONE
    }

    private static final BooleanSupplier ALWAYS = () -> true;

    private final Optional<S> from;
    private final Trigger trigger;
    private final Optional<E> event;
    private final S to;
    private final BooleanSupplier guard;

    private Transition(Optional<S> from, Trigger trigger, Optional<E> event, S to, BooleanSupplier guard) {
        this.from = from;
        this.trigger = trigger;
        this.event = event;
        this.to = Objects.requireNonNull(to, "to");
        this.guard = Objects.requireNonNull(guard, "guard");
    }

    static <S, E> Transition<S, E> onEvent(Optional<S> from, E event, S to, BooleanSupplier guard) {
        return new Transition<>(from, Trigger.EVENT, Optional.of(event), to, guard);
    }

    static <S, E> Transition<S, E> onEvent(Optional<S> from, E event, S to) {
        return onEvent(from, event, to, ALWAYS);
    }

    static <S, E> Transition<S, E> onAnyEvent(S from, S to, BooleanSupplier guard) {
        return new Transition<>(Optional.of(from), Trigger.ANY_EVENT, Optional.empty(), to, guard);
    }

    static <S, E> Transition<S, E> onAnyEvent(S from, S to) {
        return onAnyEvent(from, to, ALWAYS);
    }

    static <S, E> Transition<S, E> whenDone(S from, S to, BooleanSupplier guard) {
        return new Transition<>(Optional.of(from), Trigger.DONE, Optional.empty(), to, guard);
    }

    static <S, E> Transition<S, E> whenDone(S from, S to) {
        return whenDone(from, to, ALWAYS);
    }

    static <S, E> Transition<S, E> direct(Optional<S> from, S to) {
        return new Transition<>(from, Trigger.NONE, Optional.empty(), to, ALWAYS);
    }

    /** Empty if this applies in any state. */
    public Optional<S> from() {
        return from;
    }

    /** Empty if this does not react to one certain event. */
    public Optional<E> event() {
        return event;
    }

    public S to() {
        return to;
    }

    public boolean isOnAnyEvent() {
        return trigger == Trigger.ANY_EVENT;
    }

    /** Whether this is taken by itself, once a final state in {@link #from()} is entered. */
    public boolean isWhenDone() {
        return trigger == Trigger.DONE;
    }

    public boolean isGuarded() {
        return guard != ALWAYS;
    }

    boolean isOpen() {
        return guard.getAsBoolean();
    }

    /** Whether the other, coming later, is never reached because of this one. */
    boolean hides(Transition<S, E> later) {
        return !isGuarded() && trigger == later.trigger && event.equals(later.event)
                && (trigger != Trigger.NONE || to.equals(later.to));
    }

    /** E.g. {@code Red --Go--> Green}, with {@code *} for any state or event. */
    @Override
    public String toString() {
        String start = from.isPresent() ? from.get().toString() : "*";
        String label = switch (trigger) {
            case EVENT -> " --" + event.get() + "--> ";
            case ANY_EVENT -> " --*--> ";
            case DONE -> " (done) --> ";
            case NONE -> " --> ";
        };
        return start + label + to;
    }

}
