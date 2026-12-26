package com.calpano.finsta;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

/** Walks through a definition for {@link FsmDefinition#problems()}. */
final class ProblemFinder<S, E> {

    private final FsmDefinition<S, E> definition;

    ProblemFinder(FsmDefinition<S, E> definition) {
        this.definition = definition;
    }

    List<Problem<S>> find() {
        Set<S> innermost = reachedInnermost();
        Set<S> reached = new LinkedHashSet<>();
        innermost.forEach(state -> reached.addAll(definition.path(state)));
        List<Problem<S>> problems = new ArrayList<>();
        for (S state : definition.states()) {
            Optional<S> parent = definition.parent(state);
            if (!reached.contains(state) && (parent.isEmpty() || reached.contains(parent.get()))) {
                problems.add(new Problem<>(Problem.Kind.UNREACHABLE, state));
            }
            if (innermost.contains(state) && !definition.isEnd(state) && isDeadEnd(state)) {
                problems.add(new Problem<>(Problem.Kind.DEAD_END, state));
            }
            if (definition.transitionsFrom(state).stream().anyMatch(Transition::isWhenDone)
                    && definition.children(state).stream().noneMatch(definition::isFinal)) {
                problems.add(new Problem<>(Problem.Kind.NEVER_DONE, state));
            }
        }
        return problems;
    }

    private Set<S> reachedInnermost() {
        Set<S> reached = new LinkedHashSet<>();
        Queue<S> next = new ArrayDeque<>();
        next.add(definition.innermost(definition.initial()));
        while (!next.isEmpty()) {
            S state = next.remove();
            if (reached.add(state)) {
                next.addAll(following(state));
            }
        }
        return reached;
    }

    private boolean isDeadEnd(S state) {
        return following(state).stream().allMatch(state::equals);
    }

    private List<S> following(S state) {
        List<Transition<S, E>> rules = definition.rulesForGoTo(state);
        rules.addAll(definition.rulesWhenDone(state));
        List<S> following = new ArrayList<>();
        rules.forEach(rule -> following.add(definition.innermost(rule.to())));
        return following;
    }

}
