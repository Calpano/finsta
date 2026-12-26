package com.calpano.finsta;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Writes a definition as a PlantUML state diagram. */
final class PlantUml<S, E> {

    private static final String CURRENT = " #ffe0b2;line:e65100";
    private static final String KEPT_AS_IS = " _-.,:()/";

    private final FsmDefinition<S, E> definition;
    private final Optional<S> current;
    private final Map<S, String> ids = new HashMap<>();
    private final StringBuilder out = new StringBuilder();

    PlantUml(FsmDefinition<S, E> definition, Optional<S> current) {
        this.definition = definition;
        this.current = current;
        definition.states().forEach(state -> ids.put(state, "s" + ids.size()));
        write();
    }

    @Override
    public String toString() {
        return out.toString();
    }

    private void write() {
        out.append("@startuml\nhide empty description\n");
        for (S state : definition.states()) {
            if (definition.parent(state).isEmpty()) {
                state(state, "");
            }
        }
        if (!definition.transitionsFromAnyState().isEmpty()) {
            out.append("state \"any state\" as any #line.dashed\n");
        }
        out.append("[*] --> ").append(ids.get(definition.initial())).append('\n');
        for (Transition<S, E> transition : definition.transitions()) {
            String label = label(transition);
            out.append(transition.from().isPresent() ? ids.get(transition.from().get()) : "any").append(" --> ")
                    .append(ids.get(transition.to())).append(label.isEmpty() ? "" : " : " + label).append('\n');
        }
        out.append("@enduml\n");
    }

    private void state(S state, String indent) {
        String id = ids.get(state);
        out.append(indent).append("state \"").append(escape(state.toString())).append("\" as ").append(id);
        if (current.isPresent() && current.get().equals(state)) {
            out.append(CURRENT);
        }
        if (!definition.children(state).isEmpty()) {
            out.append(" {\n");
            for (S child : definition.children(state)) {
                state(child, indent + "  ");
            }
            out.append(indent).append("  [*] --> ").append(ids.get(definition.children(state).get(0))).append('\n');
            out.append(indent).append('}');
        }
        out.append('\n');
        if (definition.isFinal(state)) {
            out.append(indent).append(id).append(" --> [*]\n");
        }
    }

    private static <S, E> String label(Transition<S, E> transition) {
        String label = "";
        if (transition.event().isPresent()) {
            label = escape(transition.event().get().toString());
        } else if (transition.isOnAnyEvent()) {
            label = "any event";
        } else if (transition.isWhenDone()) {
            label = "done";
        }
        return transition.isGuarded() ? label + " [guarded]" : label;
    }

    /** Keeps PlantUML from reading names as markup, such as {@code __x__} for underlined. */
    private static String escape(String name) {
        StringBuilder escaped = new StringBuilder();
        char before = ' ';
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean plain = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c > 127
                    || KEPT_AS_IS.indexOf(c) >= 0 && (c == ' ' || c != before);
            if (plain) {
                escaped.append(c);
            } else if (c == '\n') {
                escaped.append("\\n");
            } else {
                String hex = Integer.toHexString(c).toUpperCase();
                escaped.append("<U+").append("0000".substring(hex.length())).append(hex).append('>');
            }
            before = c;
        }
        return escaped.toString();
    }

}
