package com.calpano.finsta;

import java.util.Optional;

/**
 * What happened when a machine took a transition.
 *
 * @param from       the innermost state before
 * @param event      what was fired; empty for {@link Fsm#goTo}, and if a state was done
 * @param to         the innermost state after
 * @param transition the rule by which it happened
 */
public record Change<S, E>(S from, Optional<E> event, S to, Transition<S, E> transition) {

    /** E.g. {@code Red --Go--> Green}. */
    @Override
    public String toString() {
        return from + (event.isPresent() ? " --" + event.get() + "--> " : " --> ") + to;
    }

}
