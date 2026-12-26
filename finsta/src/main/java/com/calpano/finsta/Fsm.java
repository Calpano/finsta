package com.calpano.finsta;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A running machine: it is in one innermost state and in all states around that, and changes this as its
 * {@link FsmDefinition} allows. Not thread-safe.
 * <p>
 * On a change, first the exit listeners are called, from the innermost state outwards, while {@link #state()} is still the
 * old state. Then the state changes, and the enter listeners are called from outside inwards, and at last the transition
 * listeners. States around both the old state and the target are neither left nor entered. The target itself always is
 * entered, so a transition from a state to itself leaves and enters it.
 * <p>
 * If an exit listener throws, the state stays as it was; if a later one throws, the state has changed. Either way, events
 * still waiting from {@link #post} are dropped. Listeners and guards must not change the state, except by {@link #post};
 * all else is refused with an {@link IllegalStateException}.
 */
public final class Fsm<S, E> {

    /** Makes each registration distinct, even of the same listener. */
    private static final class Registration<S, E> {

        final Consumer<? super Change<S, E>> listener;

        Registration(Consumer<? super Change<S, E>> listener) {
            this.listener = Objects.requireNonNull(listener, "listener");
        }

    }

    /** Saves and restores the data that belongs to a state. */
    private record Keeper(Supplier<String> save, Consumer<String> restore) {

    }

    private final FsmDefinition<S, E> definition;
    private final Map<S, List<Registration<S, E>>> exitListeners = new LinkedHashMap<>();
    private final Map<S, List<Registration<S, E>>> enterListeners = new LinkedHashMap<>();
    private final List<Registration<S, E>> transitionListeners = new ArrayList<>();
    private final Map<S, Keeper> keepers = new LinkedHashMap<>();
    private final Queue<E> waiting = new ArrayDeque<>();
    private S state;
    private boolean changing;

    Fsm(FsmDefinition<S, E> definition, S state) {
        this.definition = definition;
        this.state = state;
    }

    public FsmDefinition<S, E> definition() {
        return definition;
    }

    /** The innermost state. */
    public S state() {
        return state;
    }

    /** All states the machine is in, from the outermost to the innermost. */
    public List<S> path() {
        return definition.path(state);
    }

    /**
     * Whether the machine is in this state or in one nested in it.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public boolean isIn(S state) throws IllegalArgumentException {
        definition.path(state);
        return path().contains(state);
    }

    /** Whether the machine is in a final state that is not nested, so that nothing is possible any more. */
    public boolean isFinished() {
        return definition.isEnd(state);
    }

    /**
     * Takes the transition for this event.
     *
     * @return what happened; the state may have changed further since, by a state being done or by events that listeners posted
     * @throws IllegalStateException if there is none in the current state, or its guard is false; or if called by a listener
     */
    public Change<S, E> fire(E event) throws IllegalStateException {
        return run(() -> take(event)).orElseThrow(
                () -> new IllegalStateException("Event [" + event + "] is not possible in [" + state + "]."));
    }

    /**
     * As {@link #fire}, but ignores an event that is not possible now.
     *
     * @return whether a transition was taken
     * @throws IllegalStateException if called by a listener
     */
    public boolean tryFire(E event) throws IllegalStateException {
        return run(() -> take(event)).isPresent();
    }

    /**
     * As {@link #tryFire}, but may be called by listeners: the event then waits until the running change and earlier posted
     * events are done. It is ignored if it is not possible then.
     */
    public void post(E event) {
        Objects.requireNonNull(event, "event");
        if (changing) {
            waiting.add(event);
        } else {
            tryFire(event);
        }
    }

    public boolean canFire(E event) {
        return firstOpen(definition.rulesFor(state, event)).isPresent();
    }

    /** Those of {@link FsmDefinition#events()} that are possible now. */
    public Set<E> possibleEvents() {
        Set<E> events = new LinkedHashSet<>(definition.events());
        events.removeIf(event -> !canFire(event));
        return events;
    }

    /**
     * Goes to the state by the first possible transition that names it as target, whatever its event; not by one for
     * when a state is done.
     *
     * @return what happened; the state may have changed further since, by a state being done or by events that listeners posted
     * @throws IllegalArgumentException if the state is not defined
     * @throws IllegalStateException    if there is no such transition from the current state, or only with a false guard; or if
     *                                  called by a listener
     */
    public Change<S, E> goTo(S target) throws IllegalArgumentException, IllegalStateException {
        return run(() -> take(definition.rulesTo(state, target), Optional.empty())).orElseThrow(
                () -> new IllegalStateException("State [" + target + "] is not possible from [" + state + "]."));
    }

    /**
     * Whether {@link #goTo} would work.
     *
     * @throws IllegalArgumentException if the state is not defined
     */
    public boolean canGoTo(S target) throws IllegalArgumentException {
        return firstOpen(definition.rulesTo(state, target)).isPresent();
    }

    /**
     * The current path as text, such as {@code Active/Playing}, from the states' {@code toString}. After that, there is a line for
     * each of these states that {@linkplain #keepData keeps data}. Does not save listeners.
     */
    public String save() {
        Map<String, String> data = new LinkedHashMap<>();
        for (S at : path()) {
            Keeper keeper = keepers.get(at);
            String kept = keeper == null ? null : keeper.save().get();
            if (kept != null) {
                data.put(definition.format(at), kept);
            }
        }
        return SavedText.write(definition.format(state), data);
    }

    /**
     * Lets {@link #save()} also save data that belongs to a state, while the machine is in it.
     *
     * @param save    gives the data as text, or null for none
     * @param restore gets the data back on {@link #restore}; not called if there was none
     * @return ends this
     * @throws IllegalArgumentException if the state is not defined
     * @throws IllegalStateException    if data is already kept for the state
     */
    public Runnable keepData(S state, Supplier<String> save, Consumer<String> restore)
            throws IllegalArgumentException, IllegalStateException {
        definition.path(state);
        if (keepers.containsKey(state)) {
            throw new IllegalStateException("Data is already kept for state [" + state + "].");
        }
        Keeper keeper = new Keeper(Objects.requireNonNull(save, "save"), Objects.requireNonNull(restore, "restore"));
        keepers.put(state, keeper);
        return () -> {
            if (keepers.get(state) == keeper) {
                keepers.remove(state);
            }
        };
    }

    /** A state diagram as PlantUML text, with the current state highlighted. */
    public String toPlantUml() {
        return new PlantUml<>(definition, Optional.of(state)).toString();
    }

    /**
     * Puts this machine into the state it, or another one, was in at {@link #save()}. Needs no transition and calls no
     * listener, but gives data back to {@link #keepData}, from the outermost state inwards. Events posted meanwhile are taken
     * afterwards.
     *
     * @throws IllegalArgumentException if there is no such state, or more than one, or if there is data for a state that keeps
     *                                  none; the machine then stays as it was
     * @throws IllegalStateException    if called by a listener
     */
    public Fsm<S, E> restore(String saved) throws IllegalArgumentException, IllegalStateException {
        run(() -> {
            SavedText text = SavedText.read(saved);
            S target = definition.parse(text.state());
            if (!definition.children(target).isEmpty()) {
                throw new IllegalArgumentException("State [" + target + "] has nested states, one of which must be saved.");
            }
            Map<Keeper, String> data = new LinkedHashMap<>();
            text.data().forEach((path, kept) -> {
                S at = definition.parse(path);
                if (!keepers.containsKey(at) || !definition.path(target).contains(at)) {
                    throw new IllegalArgumentException("Data for state [" + at + "] cannot be restored.");
                }
                data.put(keepers.get(at), kept);
            });
            state = target;
            data.forEach((keeper, kept) -> keeper.restore().accept(kept));
            return Optional.empty();
        });
        return this;
    }

    /**
     * Calls the listener before the state is left.
     *
     * @return removes the listener
     * @throws IllegalArgumentException if the state is not defined
     */
    public Runnable onExit(S state, Consumer<? super Change<S, E>> listener) throws IllegalArgumentException {
        definition.path(state);
        return listen(exitListeners.computeIfAbsent(state, k -> new ArrayList<>()), listener);
    }

    /**
     * Calls the listener after the state is entered; not for the states in which the machine starts.
     *
     * @return removes the listener
     * @throws IllegalArgumentException if the state is not defined
     */
    public Runnable onEnter(S state, Consumer<? super Change<S, E>> listener) throws IllegalArgumentException {
        definition.path(state);
        return listen(enterListeners.computeIfAbsent(state, k -> new ArrayList<>()), listener);
    }

    /**
     * Calls the listener after each change.
     *
     * @return removes the listener
     */
    public Runnable onTransition(Consumer<? super Change<S, E>> listener) {
        return listen(transitionListeners, listener);
    }

    @Override
    public String toString() {
        return "Fsm[" + definition.format(state) + "]";
    }

    private static <S, E> Runnable listen(List<Registration<S, E>> registrations, Consumer<? super Change<S, E>> listener) {
        Registration<S, E> registration = new Registration<>(listener);
        registrations.add(registration);
        return () -> registrations.remove(registration);
    }

    private void refuseWhileChanging() {
        if (changing) {
            throw new IllegalStateException("A listener or guard must not change the state, now [" + state + "]; use post.");
        }
    }

    /** Makes the change and what follows from it, then the same for all events posted meanwhile. */
    private Optional<Change<S, E>> run(Supplier<Optional<Change<S, E>>> first) {
        refuseWhileChanging();
        changing = true;
        try {
            Optional<Change<S, E>> change = first.get();
            goOnWhileDone(change);
            while (!waiting.isEmpty()) {
                goOnWhileDone(take(waiting.remove()));
            }
            return change;
        } finally {
            waiting.clear();
            changing = false;
        }
    }

    private void goOnWhileDone(Optional<Change<S, E>> change) {
        Optional<Change<S, E>> latest = change;
        while (latest.isPresent()) {
            latest = take(definition.rulesWhenDone(state), Optional.empty());
        }
    }

    private Optional<Change<S, E>> take(E event) {
        return take(definition.rulesFor(state, event), Optional.of(event));
    }

    private Optional<Change<S, E>> take(List<Transition<S, E>> rules, Optional<E> event) {
        Optional<Transition<S, E>> rule = firstOpen(rules);
        if (rule.isEmpty()) {
            return Optional.empty();
        }
        S target = rule.get().to();
        List<S> before = path();
        List<S> after = definition.path(definition.innermost(target));
        int kept = 0;
        int most = Math.min(before.size(), definition.path(target).size() - 1);
        while (kept < most && before.get(kept).equals(after.get(kept))) {
            kept++;
        }
        Change<S, E> change = new Change<>(state, event, after.get(after.size() - 1), rule.get());
        for (int i = before.size() - 1; i >= kept; i--) {
            call(exitListeners.getOrDefault(before.get(i), Collections.emptyList()), change);
        }
        state = change.to();
        for (int i = kept; i < after.size(); i++) {
            call(enterListeners.getOrDefault(after.get(i), Collections.emptyList()), change);
        }
        call(transitionListeners, change);
        return Optional.of(change);
    }

    private static <S, E> Optional<Transition<S, E>> firstOpen(List<Transition<S, E>> rules) {
        for (Transition<S, E> rule : rules) {
            if (rule.isOpen()) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    /** Calls a copy, as a listener may add or remove listeners. */
    private static <S, E> void call(List<Registration<S, E>> registrations, Change<S, E> change) {
        for (Registration<S, E> registration : new ArrayList<>(registrations)) {
            registration.listener.accept(change);
        }
    }

}
