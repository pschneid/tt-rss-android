package org.fox.ttrss;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import org.junit.Test;
import org.mockito.MockedStatic;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import okhttp3.Credentials;

public class ApiCommonTest {
    @Test
    public void sendsUnmodifiedPasswordsButLogsNeitherPayloadsNorSensitiveUrl() throws Exception {
        assertTransport("{\"status\":0,\"content\":{\"session_id\":\"returned-secret\"}}",
                ApiCommon.ApiError.SUCCESS);
    }

    @Test
    public void malformedResponseCannotLeakSecretsThroughExceptionLogs() throws Exception {
        assertTransport("not-json returned-secret", ApiCommon.ApiError.PARSE_ERROR);
    }

    private void assertTransport(String response, ApiCommon.ApiError expectedError) throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        try (ServerSocket server = new ServerSocket(0, 1,
                InetAddress.getByAddress(new byte[] {127, 0, 0, 1}))) {
            server.setSoTimeout(10000);
            CompletableFuture<Void> responseSent = CompletableFuture.runAsync(() -> {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(10000);
                    BufferedReader input = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    int length = 0;
                    String line;
                    while ((line = input.readLine()) != null && !line.isEmpty()) {
                        if (line.startsWith("Content-Length: "))
                            length = Integer.parseInt(line.substring("Content-Length: ".length()));
                        if (line.startsWith("Authorization: "))
                            authorization.set(line.substring("Authorization: ".length()));
                    }
                    StringBuilder body = new StringBuilder();
                    for (int i = 0; i < length; i++) body.append((char) input.read());
                    requestBody.set(body.toString());
                    byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                    OutputStream output = socket.getOutputStream();
                    output.write(("HTTP/1.1 200 OK\r\nContent-Length: " + bytes.length
                            + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    output.write(bytes);
                    output.flush();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            Context context = mock(Context.class);
            SharedPreferences prefs = mock(SharedPreferences.class);
            when(context.getSharedPreferences(anyString(), anyInt())).thenReturn(prefs);
            when(context.getPackageName()).thenReturn("org.fox.ttrss.debug");
            PackageManager packages = mock(PackageManager.class);
            when(context.getPackageManager()).thenReturn(packages);
            when(packages.getPackageInfo("org.fox.ttrss.debug", 0)).thenReturn(new PackageInfo());
            when(prefs.getBoolean("transport_debugging", false)).thenReturn(true);
            when(prefs.getString("ttrss_url", "")).thenReturn(
                    "http://url-user:url-secret@127.0.0.1:" + server.getLocalPort());
            when(prefs.getString("http_login", "")).thenReturn("http-user");
            when(prefs.getString("http_password", "")).thenReturn(" http-secret ");
            HashMap<String, String> params = new HashMap<>();
            params.put("op", "login");
            params.put("user", "test-user");
            params.put("password", " api-secret ");
            params.put("sid", "request-secret");
            ApiCommon.ApiCaller caller = mock(ApiCommon.ApiCaller.class);
            List<String> logs = new ArrayList<>();
            try (MockedStatic<Log> log = mockStatic(Log.class, invocation -> {
                for (Object argument : invocation.getArguments())
                    logs.add(String.valueOf(argument));
                return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
            })) {
                JsonElement result = ApiCommon.performRequest(context, params, caller);
                org.mockito.Mockito.verify(caller).setLastError(expectedError);
                if (expectedError == ApiCommon.ApiError.SUCCESS)
                    assertEquals("returned-secret", result.getAsJsonObject().get("session_id").getAsString());
            }

            responseSent.get(15, TimeUnit.SECONDS);
            assertEquals(" api-secret ", JsonParser.parseString(requestBody.get())
                    .getAsJsonObject().get("password").getAsString());
            assertEquals(Credentials.basic("http-user", " http-secret "), authorization.get());
            assertFalse(logs.isEmpty());
            String combined = String.join("\n", logs);
            for (String secret : List.of("api-secret", "http-secret", "request-secret",
                    "returned-secret", "url-secret", "test-user", "http-user")) {
                assertFalse("Sensitive data in logs: " + secret, combined.contains(secret));
            }
        }
    }
}
