package org.fox.ttrss;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.SharedPreferences;

import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

import java.util.HashMap;

public class LoginCredentialsTest {
    @Test
    public void normalLoginPreservesLeadingAndTrailingPasswordWhitespace() {
        OnlineActivity activity = mock(OnlineActivity.class, CALLS_REAL_METHODS);
        activity.m_prefs = mock(SharedPreferences.class);
        doReturn(null).when(activity).findViewById(R.id.loading_message);
        when(activity.m_prefs.getString("ttrss_url", "")).thenReturn("https://example.com");
        when(activity.m_prefs.getString("login", "")).thenReturn(" reader ");
        when(activity.m_prefs.getString("password", "")).thenReturn(" \tsecret \n");
        try (MockedConstruction<OnlineActivity.LoginRequest> requests =
                     mockConstruction(OnlineActivity.LoginRequest.class)) {
            activity.login(false, null);
            ArgumentCaptor<HashMap<String, String>> params = ArgumentCaptor.captor();
            verify(requests.constructed().get(0)).execute(params.capture());
            assertEquals("reader", params.getValue().get("user"));
            assertEquals(" \tsecret \n", params.getValue().get("password"));
        }
    }
}
