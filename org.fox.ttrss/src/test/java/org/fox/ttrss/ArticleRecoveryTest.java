package org.fox.ttrss;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import android.content.SharedPreferences;
import android.os.Handler;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;

import com.google.gson.JsonParser;

import org.fox.ttrss.types.Article;
import org.fox.ttrss.types.Feed;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;

public class ArticleRecoveryTest {
    @Rule
    public InstantTaskExecutorRule taskExecutorRule = new InstantTaskExecutorRule();

    @Test
    public void restoresExactArticleEvenIfItIsNoLongerInUnreadHeadlines() {
        try (RecoveryFixture fixture = new RecoveryFixture()) {
            fixture.respondWith("[{\"id\":42,\"title\":\"Restored\",\"content\":\"<p>Text</p>\",\"unread\":false}]");

            fixture.model.recoverArticle(42, fixture.feed, 800);
            fixture.completeRequest();

            Article restored = fixture.model.getActiveArticle();
            assertEquals(42, restored.id);
            assertEquals("Restored", restored.title);
            assertFalse(restored.unread);
            assertEquals(1, fixture.model.getArticles().getValue().size());
            assertTrue(fixture.model.isRecoveredArticle());
            assertFalse(fixture.model.isLazyLoadEnabled());
            assertFalse(fixture.model.isLoading());
            assertNull(fixture.model.getRecoveryError().getValue());
        }
    }

    @Test
    public void failedRecoveryCanBeRetriedWithoutLosingTargetArticle() {
        try (RecoveryFixture fixture = new RecoveryFixture()) {
            fixture.api.when(() -> ApiCommon.performRequest(eq(fixture.application), any(), any()))
                    .thenAnswer(invocation -> {
                        invocation.getArgument(2, ApiCommon.ApiCaller.class)
                                .setLastError(ApiCommon.ApiError.IO_ERROR);
                        return null;
                    });
            fixture.model.recoverArticle(42, fixture.feed, 800);
            fixture.completeRequest();
            assertEquals(ApiCommon.ApiError.IO_ERROR, fixture.model.getRecoveryError().getValue());
            assertFalse(fixture.model.isLoading());
            assertTrue(fixture.model.getArticles().getValue().isEmpty());

            fixture.respondWith("[{\"id\":42,\"title\":\"Restored\"}]");
            fixture.model.recoverArticle(42, fixture.feed, 800);
            assertNull(fixture.model.getRecoveryError().getValue());
            fixture.completeRequest();
            assertEquals(42, fixture.model.getActiveArticle().id);
        }
    }

    @Test
    public void missingArticleReportsErrorRatherThanClosingOrOpeningDifferentArticle() {
        try (RecoveryFixture fixture = new RecoveryFixture()) {
            fixture.respondWith("[{\"id\":99,\"title\":\"Not the selected article\"}]");
            fixture.model.recoverArticle(42, fixture.feed, 800);
            fixture.completeRequest();
            assertEquals(ApiCommon.ApiError.ARTICLE_NOT_FOUND, fixture.model.getRecoveryError().getValue());
            assertTrue(fixture.model.getArticles().getValue().isEmpty());
            assertNull(fixture.model.getActiveArticle());
            assertFalse(fixture.model.isLoading());
        }
    }

    @Test
    public void malformedRecoveryReportsParseError() {
        try (RecoveryFixture fixture = new RecoveryFixture()) {
            fixture.respondWith("{}");
            fixture.model.recoverArticle(42, fixture.feed, 800);
            fixture.completeRequest();
            assertEquals(ApiCommon.ApiError.PARSE_ERROR, fixture.model.getRecoveryError().getValue());
            assertFalse(fixture.model.isLoading());
        }
    }

    @Test
    public void supersededRecoveryCannotOverwriteNewFeedOrStopItsLoading() {
        try (RecoveryFixture fixture = new RecoveryFixture()) {
            fixture.respondWith("[{\"id\":42,\"title\":\"Old recovery\"}]");
            fixture.model.recoverArticle(42, fixture.feed, 800);
            fixture.model.startLoading(false, new Feed(99), 800);
            fixture.completeRequest();
            assertTrue(fixture.model.getArticles().getValue().isEmpty());
            assertNull(fixture.model.getActiveArticle());
            assertTrue(fixture.model.isLoading());
            assertFalse(fixture.model.isRecoveredArticle());
        }
    }

    private static class RecoveryFixture implements AutoCloseable {
        final Application application = mock(Application.class);
        final Feed feed = new Feed(Feed.FRESH);
        final MockedConstruction<Handler> handlers;
        final MockedStatic<Application> app = mockStatic(Application.class);
        final MockedStatic<ApiCommon> api = mockStatic(ApiCommon.class);
        final ArticleModel model;
        final List<Runnable> requests = new ArrayList<>();

        RecoveryFixture() {
            SharedPreferences preferences = mock(SharedPreferences.class);
            when(application.getSharedPreferences(anyString(), anyInt())).thenReturn(preferences);
            when(application.getSessionId()).thenReturn("test-session");
            when(preferences.getString("view_mode", "adaptive")).thenReturn("unread");
            app.when(Application::getInstance).thenReturn(application);
            handlers = mockConstruction(Handler.class, (handler, context) ->
                    when(handler.post(any(Runnable.class))).thenAnswer(invocation -> {
                        invocation.getArgument(0, Runnable.class).run();
                        return true;
                    }));
            model = new ArticleModel(application);
            model.m_executor = mock(ExecutorService.class);
            doAnswer(invocation -> {
                requests.add(invocation.getArgument(0, Runnable.class));
                return null;
            }).when(model.m_executor).execute(any(Runnable.class));
        }

        void respondWith(String json) {
            api.when(() -> ApiCommon.performRequest(eq(application), any(), any()))
                    .thenAnswer(invocation -> {
                        java.util.HashMap<?, ?> params = invocation.getArgument(1);
                        assertEquals("getArticle", params.get("op"));
                        assertEquals("42", params.get("article_id"));
                        assertEquals("test-session", params.get("sid"));
                        invocation.getArgument(2, ApiCommon.ApiCaller.class)
                                .setLastError(ApiCommon.ApiError.SUCCESS);
                        return JsonParser.parseString(json);
                    });
        }

        void completeRequest() {
            requests.remove(0).run();
        }

        @Override
        public void close() {
            handlers.close();
            api.close();
            app.close();
        }
    }
}
