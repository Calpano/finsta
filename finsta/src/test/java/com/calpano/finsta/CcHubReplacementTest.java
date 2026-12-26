package com.calpano.finsta;

import org.junit.jupiter.api.Test;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The machines for which cc-hub uses its HierarchicalStateMachine, with finsta. */
class CcHubReplacementTest {

    private enum MainState {
        Welcome, Home, Loading, Session
    }

    private enum MouseState {
        Pointing, LeftDown, RightDown, LeftDragging, RightDragging
    }

    /** As in AppState. */
    @Test
    void appState() {
        Fsm<MainState, Void> app = FsmDefinition.<MainState, Void>startingIn(MainState.Welcome)
                .transition(MainState.Welcome, MainState.Loading)
                .transition(MainState.Loading, MainState.Session)
                .transition(MainState.Session, MainState.Home)
                .transition(MainState.Home, MainState.Loading)
                .build().start();
        assertThat(app.goTo(MainState.Loading).from()).isEqualTo(MainState.Welcome);
        assertThat(app.goTo(MainState.Session).from()).isEqualTo(MainState.Loading);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> app.goTo(MainState.Welcome));
        assertThat(e).hasMessageThat().isEqualTo("State [Welcome] is not possible from [Session].");
        assertThat(app.state()).isEqualTo(MainState.Session);
    }

    /** As in MouseDragAndClickComposer: a row per state, with x for each state that can follow. */
    @Test
    void mouseState() {
        String[] table = {"xxx..", "x.xx.", "xx..x", "x.x..", "xx..."};
        FsmDefinition.Builder<MouseState, Void> builder = FsmDefinition.<MouseState, Void>startingIn(MouseState.Pointing)
                .transition(MouseState.Pointing, MouseState.Pointing)
                .transition(MouseState.Pointing, MouseState.LeftDown)
                .transition(MouseState.Pointing, MouseState.RightDown)
                .transition(MouseState.LeftDown, MouseState.Pointing)
                .transition(MouseState.LeftDown, MouseState.LeftDragging)
                .transition(MouseState.LeftDown, MouseState.RightDown)
                .transition(MouseState.RightDown, MouseState.Pointing)
                .transition(MouseState.RightDown, MouseState.RightDragging)
                .transition(MouseState.RightDown, MouseState.LeftDown)
                .transition(MouseState.LeftDragging, MouseState.Pointing)
                .transition(MouseState.LeftDragging, MouseState.RightDown)
                .transition(MouseState.RightDragging, MouseState.Pointing)
                .transition(MouseState.RightDragging, MouseState.LeftDown);
        FsmDefinition<MouseState, Void> definition = builder.build();
        for (MouseState from : MouseState.values()) {
            for (MouseState to : MouseState.values()) {
                assertThat(definition.startIn(from).canGoTo(to)).isEqualTo(table[from.ordinal()].charAt(to.ordinal()) == 'x');
            }
        }
    }

}
