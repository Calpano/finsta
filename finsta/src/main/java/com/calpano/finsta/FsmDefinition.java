package com.calpano.finsta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Which states there are, how they are nested, and which transitions there are. Immutable, so any number of machines can
 * share one. States and events are usually enums; other types need {@code equals} and {@code hashCode}. To use an enum per
 * level of nesting, let them implement a common interface and use that as the type of states.
 *
 * @param <S> type of states
 * @param <E> type of events
 */
public final class FsmDefinition<S, E> {

    /** Between the states of a {@linkplain Fsm#save() saved} path. */
    private static final String SEPARATOR = "/";

    /** One state with its place in the tree and the transitions that leave it. */
    private static final class Node<S, E> {

        final Optional<S> parent;
        /** The first one is the initial one. */
        final List<S> children;
        final List<Transition<S, E>> transitions;
        final boolean isFinal;

        Node(Optional<S> parent, List<S> children, List<Transition<S, E>> transitions, boolean isFinal) {
            this.parent = parent;
            this.children = children;
            this.transitions = transitions;
            this.isFinal = isFinal;
        }

    }

    private final S initial;
    private final Map<S, Node<S, E>> nodes;
    private final List<Transition<S, E>> fromAnyState;
    private final Set<E> events;

    private FsmDefinition(S initial, Map<S, Node<S, E>> nodes, List<Transition<S, E>> fromAnyState) {
        this.initial = initial;
        this.nodes = nodes;
        this.fromAnyState = fromAnyState;
        Set<E> found = new LinkedHashSet<>();
        for (Transition<S, E> transition : transitions()) {
            transition.event().ifPresent(found::add);
        }
        this.events = Collections.unmodifiableSet(found);
    }

    /** Starts a definition whose machines begin in the given state. */
    public static <S, E> Builder<S, E> startingIn(S initial) {
        return new Builder<>(initial);
    }

    public S initial() {
        return initial;
    }

    /** All states of all levels, in the order in which they were first mentioned. */
    public Set<S> states() {
        return Collections.unmodifiableSet(nodes.keySet());
    }

    /** All events that a transition names. */
    public Set<E> events() {
        return events;
    }

    /** Those of each state, then those from any state. */
    public List<Transition<S, E>> transitions() {
        List<Transition<S, E>> all = new ArrayList<>();
        nodes.values().forEach(node -> all.addAll(node.transitions));
        all.addAll(fromAnyState);
        return Collections.unmodifiableList(all);
    }

    /**
     * Those defined for exactly this state, not those of its parents or from any state.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public List<Transition<S, E>> transitionsFrom(S state) throws IllegalArgumentException {
        return Collections.unmodifiableList(node(state).transitions);
    }

    /**
     * The state that this one is directly nested in.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public Optional<S> parent(S state) throws IllegalArgumentException {
        return node(state).parent;
    }

    /**
     * The states directly nested in this one, first the initial one.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public List<S> children(S state) throws IllegalArgumentException {
        return Collections.unmodifiableList(node(state).children);
    }

    /**
     * Whether what is around this state is done when it is entered.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public boolean isFinal(S state) throws IllegalArgumentException {
        return node(state).isFinal;
    }

    /**
     * Likely mistakes: states that are never reached, dead ends, and transitions that wait for an end that never comes. Assumes
     * that machines begin in the initial state, and that each guard can be true. Meant for tests, which can expect this to be
     * empty.
     */
    public List<Problem<S>> problems() {
        return new ProblemFinder<>(this).find();
    }

    /** A state diagram as PlantUML text. */
    public String toPlantUml() {
        return new PlantUml<>(this, Optional.empty()).toString();
    }

    /**
     * From the outermost state to this one.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public List<S> path(S state) throws IllegalArgumentException {
        List<S> path = new ArrayList<>();
        for (Optional<S> at = Optional.of(state); at.isPresent(); at = node(at.get()).parent) {
            path.add(at.get());
        }
        Collections.reverse(path);
        return Collections.unmodifiableList(path);
    }

    /** A new machine in the initial state. */
    public Fsm<S, E> start() {
        return startIn(initial);
    }

    /**
     * A new machine in the given state, or in its initial nested state.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public Fsm<S, E> startIn(S state) throws IllegalArgumentException {
        return new Fsm<>(this, innermost(state));
    }

    /**
     * A new machine in the state that another one was in at {@link Fsm#save()}. No listener is called. If the text has data of
     * states, use {@link #start()}, {@link Fsm#keepData} and {@link Fsm#restore} instead.
     *
     * @throws IllegalArgumentException if there is no such state, or more than one, or if there is data
     */
    public Fsm<S, E> resume(String saved) throws IllegalArgumentException {
        return start().restore(saved);
    }

    /** The state itself, or its initial nested state, or that one's, and so on. */
    S innermost(S state) {
        S at = state;
        while (!node(at).children.isEmpty()) {
            at = node(at).children.get(0);
        }
        return at;
    }

    /**
     * The rules for an event, best first. An inner state goes before the one it is nested in. In a state, a named event goes
     * before any event. The rules from any state count as those of the outermost level.
     */
    List<Transition<S, E>> rulesFor(S state, E event) {
        List<Transition<S, E>> rules = new ArrayList<>();
        if (isEnd(state)) {
            return rules;
        }
        Optional<E> wanted = Optional.of(event);
        for (Optional<S> at = Optional.of(state); at.isPresent(); at = node(at.get()).parent) {
            Node<S, E> node = node(at.get());
            addMatching(rules, node.transitions, wanted);
            if (node.parent.isEmpty()) {
                addMatching(rules, fromAnyState, wanted);
            }
            for (Transition<S, E> transition : node.transitions) {
                if (transition.isOnAnyEvent()) {
                    rules.add(transition);
                }
            }
        }
        return rules;
    }

    /** The rules that apply because this state was entered. */
    List<Transition<S, E>> rulesWhenDone(S state) {
        List<Transition<S, E>> rules = new ArrayList<>();
        Node<S, E> node = node(state);
        if (node.isFinal && node.parent.isPresent()) {
            for (Transition<S, E> transition : node(node.parent.get()).transitions) {
                if (transition.isWhenDone()) {
                    rules.add(transition);
                }
            }
        }
        return rules;
    }

    /** Whether nothing leads on from here, as intended. */
    boolean isEnd(S state) {
        Node<S, E> node = node(state);
        return node.isFinal && node.parent.isEmpty();
    }

    /** The rules that lead to the target, best first. */
    List<Transition<S, E>> rulesTo(S state, S target) {
        node(target);
        List<Transition<S, E>> rules = rulesForGoTo(state);
        rules.removeIf(rule -> !rule.to().equals(target));
        return rules;
    }

    /** All rules that apply in the state, except those for when it is done. */
    List<Transition<S, E>> rulesForGoTo(S state) {
        List<Transition<S, E>> rules = new ArrayList<>();
        if (isEnd(state)) {
            return rules;
        }
        for (Optional<S> at = Optional.of(state); at.isPresent(); at = node(at.get()).parent) {
            rules.addAll(node(at.get()).transitions);
        }
        rules.addAll(fromAnyState);
        rules.removeIf(Transition::isWhenDone);
        return rules;
    }

    List<Transition<S, E>> transitionsFromAnyState() {
        return fromAnyState;
    }

    /** The path as text. */
    String format(S state) {
        StringBuilder text = new StringBuilder();
        for (S at : path(state)) {
            text.append(text.length() == 0 ? "" : SEPARATOR).append(at);
        }
        return text.toString();
    }

    /** The state with this path. Compares texts instead of splitting, as names may contain the separator. */
    S parse(String saved) {
        List<S> found = new ArrayList<>();
        nodes.forEach((state, node) -> {
            if (format(state).equals(saved)) {
                found.add(state);
            }
        });
        if (found.size() != 1) {
            throw new IllegalArgumentException((found.isEmpty() ? "No" : "More than one") + " state is saved as [" + saved + "].");
        }
        return found.get(0);
    }

    private Node<S, E> node(S state) {
        Node<S, E> node = nodes.get(state);
        if (node == null) {
            throw new IllegalArgumentException("State [" + state + "] has not been defined.");
        }
        return node;
    }

    private static <S, E> void addMatching(List<Transition<S, E>> rules, List<Transition<S, E>> from, Optional<E> event) {
        for (Transition<S, E> transition : from) {
            if (transition.event().equals(event)) {
                rules.add(transition);
            }
        }
    }

    /**
     * Collects states and transitions. States used in a transition need no separate mention.
     * <p>
     * Of several transitions for the same state and event, the first with a true guard is taken. Guards are shared by all
     * machines of the definition: if one reads data of a single machine, build a definition for each. A guard should only
     * read, not change anything. No transition can leave a final state, but those of the states around it apply.
     */
    public static final class Builder<S, E> {

        private final S initial;
        private final Map<S, List<Transition<S, E>>> outgoing = new LinkedHashMap<>();
        private final List<Transition<S, E>> fromAnyState = new ArrayList<>();
        private final Map<S, S> parents = new LinkedHashMap<>();
        private final Map<S, List<S>> children = new LinkedHashMap<>();
        private final Set<S> finals = new LinkedHashSet<>();

        private Builder(S initial) {
            this.initial = initial;
            state(initial);
        }

        /** Defines a state, needed only for one that nothing else mentions. See also {@link #finalStates}. */
        public Builder<S, E> state(S state) {
            outgoing.computeIfAbsent(Objects.requireNonNull(state, "state"), k -> new ArrayList<>());
            return this;
        }

        /**
         * Defines states that end what they are nested in, for {@link #whenDone(Object, Object)}. A final state that is not nested
         * ends the machine, so that nothing is possible any more, not even from any state.
         *
         * @throws IllegalArgumentException if transitions leave a state, or others are nested in it
         */
        @SafeVarargs
        public final Builder<S, E> finalStates(S... states) throws IllegalArgumentException {
            for (S state : states) {
                state(state);
                if (!outgoing.get(state).isEmpty() || children.containsKey(state)) {
                    throw new IllegalArgumentException("State [" + state + "] cannot be final, as it has transitions or nested states.");
                }
                finals.add(state);
            }
            return this;
        }

        /**
         * Nests states in another one. Who enters the parent enters the initial child, too. While in a child, the transitions
         * of the parent also apply, unless the child has its own for the event.
         *
         * @throws IllegalArgumentException if the parent is final or already has children, a child already has a parent, or a
         *                                  state would be nested in itself
         */
        @SafeVarargs
        public final Builder<S, E> nest(S parent, S initialChild, S... otherChildren) throws IllegalArgumentException {
            List<S> nested = new ArrayList<>();
            nested.add(initialChild);
            Collections.addAll(nested, otherChildren);
            if (children.containsKey(parent)) {
                throw new IllegalArgumentException("State [" + parent + "] already has nested states.");
            }
            refuseFinal(parent);
            Set<S> outer = new LinkedHashSet<>();
            for (S at = parent; at != null; at = parents.get(at)) {
                outer.add(at);
            }
            Set<S> seen = new LinkedHashSet<>();
            for (S child : nested) {
                if (outer.contains(child)) {
                    throw new IllegalArgumentException("State [" + child + "] cannot be nested in itself.");
                }
                if (parents.containsKey(child) || !seen.add(child)) {
                    throw new IllegalArgumentException("State [" + child + "] is already nested.");
                }
            }
            state(parent);
            for (S child : nested) {
                state(child);
                parents.put(child, parent);
            }
            children.put(parent, nested);
            return this;
        }

        /**
         * On the event, go from one state to the other.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> transition(S from, E event, S to) throws IllegalArgumentException {
            return add(Transition.onEvent(Optional.of(from), event, to));
        }

        /**
         * On the event, go from one state to the other, but only while the guard is true.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> transition(S from, E event, S to, BooleanSupplier guard) throws IllegalArgumentException {
            return add(Transition.onEvent(Optional.of(from), event, to, guard));
        }

        /**
         * Allows {@link Fsm#goTo} between the states, without an event.
         *
         * @throws IllegalArgumentException if this was already allowed
         */
        public Builder<S, E> transition(S from, S to) throws IllegalArgumentException {
            return add(Transition.direct(Optional.of(from), to));
        }

        /**
         * On any event that has no transition of its own in this state, go from one state to the other.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> onAnyEvent(S from, S to) throws IllegalArgumentException {
            return add(Transition.onAnyEvent(from, to));
        }

        /**
         * As {@link #onAnyEvent(Object, Object)}, but only while the guard is true.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> onAnyEvent(S from, S to, BooleanSupplier guard) throws IllegalArgumentException {
            return add(Transition.onAnyEvent(from, to, guard));
        }

        /**
         * Once a final state directly nested in the first state is entered, go on to the other state by itself, before any
         * waiting event. Only then the transition is tried: if its guard is false, the machine stays in the final state.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> whenDone(S from, S to) throws IllegalArgumentException {
            return add(Transition.whenDone(from, to));
        }

        /**
         * As {@link #whenDone(Object, Object)}, but only if the guard is true.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> whenDone(S from, S to, BooleanSupplier guard) throws IllegalArgumentException {
            return add(Transition.whenDone(from, to, guard));
        }

        /**
         * On the event, go to the state from any state, also from itself, unless a state has its own transition for the event.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> fromAnyState(E event, S to) throws IllegalArgumentException {
            return add(Transition.onEvent(Optional.empty(), event, to));
        }

        /**
         * As {@link #fromAnyState(Object, Object)}, but only while the guard is true.
         *
         * @throws IllegalArgumentException if an earlier transition hides this one
         */
        public Builder<S, E> fromAnyState(E event, S to, BooleanSupplier guard) throws IllegalArgumentException {
            return add(Transition.onEvent(Optional.empty(), event, to, guard));
        }

        /**
         * Allows {@link Fsm#goTo} to the state from any state, without an event.
         *
         * @throws IllegalArgumentException if this was already allowed
         */
        public Builder<S, E> fromAnyState(S to) throws IllegalArgumentException {
            return add(Transition.direct(Optional.empty(), to));
        }

        /** This builder can be used further; that does not change what was built. */
        public FsmDefinition<S, E> build() {
            Map<S, Node<S, E>> nodes = new LinkedHashMap<>();
            outgoing.forEach((state, transitions) -> nodes.put(state, new Node<>(Optional.ofNullable(parents.get(state)),
                    children.getOrDefault(state, Collections.emptyList()), new ArrayList<>(transitions),
                    finals.contains(state))));
            return new FsmDefinition<>(initial, nodes, new ArrayList<>(fromAnyState));
        }

        private void refuseFinal(S state) {
            if (finals.contains(state)) {
                throw new IllegalArgumentException("State [" + state + "] is final, so it has no transitions or nested states.");
            }
        }

        private Builder<S, E> add(Transition<S, E> added) {
            List<Transition<S, E>> siblings = fromAnyState;
            if (added.from().isPresent()) {
                refuseFinal(added.from().get());
                state(added.from().get());
                siblings = outgoing.get(added.from().get());
            }
            state(added.to());
            for (Transition<S, E> earlier : siblings) {
                if (earlier.hides(added)) {
                    throw new IllegalArgumentException("Transition [" + added + "] can never be taken, because of [" + earlier + "].");
                }
            }
            siblings.add(added);
            return this;
        }

    }

}
