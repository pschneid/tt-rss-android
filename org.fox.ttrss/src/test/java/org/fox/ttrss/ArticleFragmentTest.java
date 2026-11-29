package org.fox.ttrss;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.fox.ttrss.types.Article;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

public class ArticleFragmentTest {
    @Test
    public void destroyingViewStopsAndDetachesWebViewBeforeDestroyingIt() {
        ArticleFixture fixture = new ArticleFixture();
        WebView web = mock(WebView.class);
        ViewGroup parent = mock(ViewGroup.class);
        when(web.getParent()).thenReturn(parent);
        fixture.createView(web);

        fixture.fragment.onDestroyView();

        verify(web).setWebViewClient(null);
        verify(web).setOnLongClickListener(null);
        verify(web).setOnCreateContextMenuListener(null);
        InOrder cleanup = inOrder(web, parent);
        cleanup.verify(web).stopLoading();
        cleanup.verify(parent).removeView(web);
        cleanup.verify(web).destroy();

        fixture.fragment.onPause();
        fixture.fragment.onResume();
        fixture.fragment.onDestroyView();
        verify(web, never()).onPause();
        verify(web, never()).onResume();
        verify(web).destroy();
    }

    @Test
    public void staleWebCallbacksCannotOpenLinksOrChangeRecreatedViewScale() {
        ArticleFixture fixture = new ArticleFixture();
        ZoomableNestedScrollWebView oldWeb = mock(ZoomableNestedScrollWebView.class);
        WebViewClient oldClient = fixture.createView(oldWeb);
        ArgumentCaptor<View.OnLongClickListener> oldLongClick = ArgumentCaptor.captor();
        verify(oldWeb).setOnLongClickListener(oldLongClick.capture());
        oldClient.onScaleChanged(oldWeb, 1f, 2f);
        verify(oldWeb).setCurrentScale(2f);

        fixture.fragment.onDestroyView();
        ZoomableNestedScrollWebView newWeb = mock(ZoomableNestedScrollWebView.class);
        WebViewClient newClient = fixture.createView(newWeb);
        WebResourceRequest request = mock(WebResourceRequest.class);
        when(request.isForMainFrame()).thenReturn(true);
        Uri uri = mock(Uri.class);
        when(request.getUrl()).thenReturn(uri);
        clearInvocations(fixture.activity);

        assertTrue(oldClient.shouldOverrideUrlLoading(oldWeb, request));
        oldClient.onScaleChanged(oldWeb, 2f, 3f);
        assertFalse(oldLongClick.getValue().onLongClick(oldWeb));
        verify(oldWeb, never()).getHitTestResult();
        verify(fixture.activity, never()).openUri(any());
        verify(newWeb, never()).setCurrentScale(anyFloat());

        assertTrue(newClient.shouldOverrideUrlLoading(newWeb, request));
        verify(fixture.activity).openUri(uri);
        newClient.onScaleChanged(newWeb, 1f, 2f);
        verify(newWeb).setCurrentScale(2f);
    }

    private static class ArticleFixture {
        final ArticleFragment fragment = mock(ArticleFragment.class, CALLS_REAL_METHODS);
        final DetailActivity activity = mock(DetailActivity.class);

        ArticleFixture() {
            Application application = mock(Application.class);
            SharedPreferences preferences = mock(SharedPreferences.class);
            when(activity.getApplicationContext()).thenReturn(application);
            when(application.getSharedPreferences(anyString(), anyInt())).thenReturn(preferences);
            doReturn(activity).when(fragment).getActivity();
            Context context = activity;
            fragment.onAttach(context);
            fragment.initialize(new Article(42));
        }

        WebViewClient createView(WebView web) {
            LayoutInflater inflater = mock(LayoutInflater.class);
            ViewGroup container = mock(ViewGroup.class);
            View root = mock(View.class);
            when(inflater.inflate(R.layout.fragment_article, container, false)).thenReturn(root);
            when(root.findViewById(R.id.article_content)).thenReturn(web);

            fragment.onCreateView(inflater, container, null);
            ArgumentCaptor<WebViewClient> client = ArgumentCaptor.captor();
            verify(web).setWebViewClient(client.capture());
            return client.getValue();
        }
    }
}
