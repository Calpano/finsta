package com.calpano.finsta;

/** A likely mistake in a {@link FsmDefinition}. */
public record Problem<S>(Kind kind, S state) {

    public enum Kind {
        /** No transitions lead to this state. States nested in it are not reported as well. */
        UNREACHABLE,
        /** No transition leads out of this innermost state, but it is not final. */
        DEAD_END,
        /** Has a transition for when it is done, but no final state is directly nested in it. */
        NEVER_DONE
    }

    @Override
    public String toString() {
        return switch (kind) {
            case UNREACHABLE -> "State [" + state + "] is never reached.";
            case DEAD_END -> "State [" + state + "] is a dead end, but not final.";
            case NEVER_DONE -> "State [" + state + "] is never done, as no final state is nested in it.";
        };
    }

}
