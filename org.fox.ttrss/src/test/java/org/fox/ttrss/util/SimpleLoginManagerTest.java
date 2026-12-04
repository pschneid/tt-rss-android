package org.fox.ttrss.util;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;

import android.content.Context;

import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

import java.util.HashMap;

public class SimpleLoginManagerTest {
    @Test
    public void shareLoginPreservesPasswordWhitespace() {
        SimpleLoginManager manager = mock(SimpleLoginManager.class, CALLS_REAL_METHODS);
        try (MockedConstruction<SimpleLoginManager.LoginRequest> requests =
                     mockConstruction(SimpleLoginManager.LoginRequest.class)) {
            manager.logIn(mock(Context.class), 7, " reader ", " \tsecret \n");
            ArgumentCaptor<HashMap<String, String>> params = ArgumentCaptor.captor();
            verify(requests.constructed().get(0)).execute(params.capture());
            assertEquals("reader", params.getValue().get("user"));
            assertEquals(" \tsecret \n", params.getValue().get("password"));
        }
    }
}
