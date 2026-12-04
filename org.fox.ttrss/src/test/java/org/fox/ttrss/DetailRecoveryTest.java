package org.fox.ttrss;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.fox.ttrss.types.Article;
import org.fox.ttrss.types.Feed;
import org.junit.Test;
import org.mockito.MockedStatic;

public class DetailRecoveryTest {
    @Test
    public void reauthenticatesBeforeFetchingMissingArticle() {
        DetailActivity activity = mock(DetailActivity.class, CALLS_REAL_METHODS);
        doNothing().when(activity).invalidateOptionsMenu();
        doNothing().when(activity).login();
        doReturn(800).when(activity).getResizeWidth();
        Feed feed = new Feed(Feed.FRESH);
        doReturn(feed).when(activity).getActiveFeed();
        Application application = mock(Application.class);
        ArticleModel model = mock(ArticleModel.class);
        try (MockedStatic<Application> app = mockStatic(Application.class)) {
            app.when(Application::getInstance).thenReturn(application);
            app.when(Application::getArticlesModel).thenReturn(model);
            activity.requestArticleRecovery(42);
            activity.retryArticleRecovery();
            verify(activity).login();
            verify(model, never()).recoverArticle(eq(42), eq(feed), anyInt());

            when(application.isSessionValid()).thenReturn(true);
            activity.loginSuccess(false);
            verify(model).recoverArticle(42, feed, 800);
        }
    }

    @Test
    public void rotationDoesNotReloadAnArticleStillInMemory() {
        DetailActivity activity = mock(DetailActivity.class, CALLS_REAL_METHODS);
        doNothing().when(activity).invalidateOptionsMenu();
        ArticleModel model = mock(ArticleModel.class);
        when(model.getById(42)).thenReturn(new Article(42));
        try (MockedStatic<Application> app = mockStatic(Application.class)) {
            app.when(Application::getArticlesModel).thenReturn(model);
            activity.requestArticleRecovery(42);
            activity.loginSuccess(false);
            verify(activity, never()).retryArticleRecovery();
        }
    }

    @Test
    public void returningToHeadlinesReloadsFeedAfterSingleArticleRecovery() {
        MasterActivity activity = mock(MasterActivity.class, CALLS_REAL_METHODS);
        doNothing().when(activity).invalidateOptionsMenu();
        doNothing().when(activity).refresh();
        ArticleModel model = mock(ArticleModel.class);
        when(model.isRecoveredArticle()).thenReturn(true);
        try (MockedStatic<Application> app = mockStatic(Application.class)) {
            app.when(Application::getArticlesModel).thenReturn(model);
            activity.loginSuccess(false);
            verify(activity).refresh();
        }
    }
}
