package org.fox.ttrss;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.MutableLiveData;
import androidx.viewpager2.widget.ViewPager2;

import org.fox.ttrss.types.Article;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.List;

public class ArticlePagerTest {
    @Rule
    public InstantTaskExecutorRule taskExecutorRule = new InstantTaskExecutorRule();

    @Test
    public void recoveredArticleKeepsItsOwnIdentityInsteadOfReusingFirstPagesFragment() {
        ArticlePager.PagerAdapter adapter = mock(ArticlePager.PagerAdapter.class, CALLS_REAL_METHODS);
        Article first = new Article(42);
        Article selected = new Article(99);
        doReturn(List.of(first, selected)).when(adapter).getCurrentList();
        long selectedId = adapter.getItemId(1);

        doReturn(List.of(selected)).when(adapter).getCurrentList();
        assertEquals(selectedId, adapter.getItemId(0));
        assertTrue(adapter.containsItem(selectedId));
        assertFalse(adapter.containsItem(first.id));
    }

    @Test
    public void destroyingViewRemovesObserversAndDetachesPager() {
        PagerFixture fixture = new PagerFixture();
        try (MockedStatic<Application> app = fixture.mockApplication();
             MockedConstruction<ArticlePager.PagerAdapter> adapters =
                     mockConstruction(ArticlePager.PagerAdapter.class)) {
            PagerView view = fixture.createView();
            assertTrue(fixture.articles.hasObservers());
            assertTrue(fixture.active.hasObservers());

            view.lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
            fixture.fragment.onDestroyView();

            assertFalse(fixture.articles.hasObservers());
            assertFalse(fixture.active.hasObservers());
            verify(view.pager).unregisterOnPageChangeCallback(view.callback);
            verify(view.pager).setAdapter(null);

            ArticlePager.PagerAdapter adapter = adapters.constructed().get(0);
            clearInvocations(view.pager, adapter);
            fixture.articles.setValue(List.of(new Article(99)));
            fixture.active.setValue(new Article(99));
            fixture.fragment.switchToArticle(true);
            fixture.fragment.syncToSharedArticles();
            verifyNoInteractions(view.pager, adapter);
            verify(fixture.model, never()).setActive(any());
        }
    }

    @Test
    public void recreatedViewUsesNewPagerAndIgnoresOldPageCallbacks() {
        PagerFixture fixture = new PagerFixture();
        try (MockedStatic<Application> app = fixture.mockApplication();
             MockedConstruction<ArticlePager.PagerAdapter> adapters =
                     mockConstruction(ArticlePager.PagerAdapter.class)) {
            PagerView oldView = fixture.createView();
            Article target = fixture.articles.getValue().get(1);
            fixture.active.setValue(target);
            verify(oldView.pager).setCurrentItem(1, false);

            oldView.lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
            fixture.fragment.onDestroyView();
            PagerView newView = fixture.createView();
            verify(newView.pager).setCurrentItem(1, false);

            List<Article> updated = List.of(fixture.articles.getValue().get(0), target, new Article(99));
            fixture.articles.setValue(updated);
            verify(adapters.constructed().get(1)).submitList(updated);
            verify(adapters.constructed().get(0), never()).submitList(updated);

            clearInvocations(fixture.activity);
            oldView.callback.onPageSelected(0);
            verify(fixture.activity, never()).onArticleSelected(any());

            newView.callback.onPageSelected(1);
            verify(fixture.activity).onArticleSelected(target);
        }
    }

    private static class PagerView {
        final ViewPager2 pager;
        final LifecycleRegistry lifecycle;
        final ViewPager2.OnPageChangeCallback callback;

        PagerView(ViewPager2 pager, LifecycleRegistry lifecycle, ViewPager2.OnPageChangeCallback callback) {
            this.pager = pager;
            this.lifecycle = lifecycle;
            this.callback = callback;
        }
    }

    private static class PagerFixture {
        final ArticlePager fragment = mock(ArticlePager.class, CALLS_REAL_METHODS);
        final DetailActivity activity = mock(DetailActivity.class);
        final ArticleModel model = mock(ArticleModel.class);
        final MutableLiveData<List<Article>> articles =
                new MutableLiveData<>(List.of(new Article(42), new Article(43)));
        final MutableLiveData<Article> active = new MutableLiveData<>(null);

        PagerFixture() {
            SharedPreferences preferences = mock(SharedPreferences.class);
            when(activity.getSharedPreferences(anyString(), anyInt())).thenReturn(preferences);
            when(activity.getPackageName()).thenReturn("org.fox.ttrss.debug");
            LifecycleRegistry activityLifecycle = new LifecycleRegistry(activity);
            when(activity.getLifecycle()).thenReturn(activityLifecycle);
            activityLifecycle.setCurrentState(Lifecycle.State.STARTED);

            doReturn(activity).when(fragment).getActivity();
            doReturn(mock(FragmentManager.class)).when(fragment).getChildFragmentManager();
            LifecycleRegistry fragmentLifecycle = new LifecycleRegistry(fragment);
            doReturn(fragmentLifecycle).when(fragment).getLifecycle();
            fragmentLifecycle.setCurrentState(Lifecycle.State.CREATED);
            Context context = activity;
            fragment.onAttach(context);
            when(model.getArticles()).thenReturn(articles);
            when(model.getActive()).thenReturn(active);
        }

        MockedStatic<Application> mockApplication() {
            MockedStatic<Application> app = mockStatic(Application.class);
            app.when(Application::getArticles).thenAnswer(invocation -> articles.getValue());
            app.when(Application::getArticlesModel).thenReturn(model);
            return app;
        }

        PagerView createView() {
            LifecycleOwner owner = mock(LifecycleOwner.class);
            LifecycleRegistry lifecycle = new LifecycleRegistry(owner);
            when(owner.getLifecycle()).thenReturn(lifecycle);
            doReturn(owner).when(fragment).getViewLifecycleOwner();
            LayoutInflater inflater = mock(LayoutInflater.class);
            ViewGroup container = mock(ViewGroup.class);
            View root = mock(View.class);
            ViewPager2 pager = mock(ViewPager2.class);
            when(inflater.inflate(R.layout.fragment_article_pager, container, false)).thenReturn(root);
            when(root.findViewById(R.id.article_pager)).thenReturn(pager);

            fragment.onCreateView(inflater, container, null);
            lifecycle.setCurrentState(Lifecycle.State.STARTED);
            ArgumentCaptor<ViewPager2.OnPageChangeCallback> callback = ArgumentCaptor.captor();
            verify(pager).registerOnPageChangeCallback(callback.capture());
            return new PagerView(pager, lifecycle, callback.getValue());
        }
    }
}
