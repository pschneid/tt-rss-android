package org.fox.ttrss;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import org.fox.ttrss.types.Article;
import org.fox.ttrss.types.Feed;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.List;

public class HeadlinesFragmentTest {
    @Rule
    public InstantTaskExecutorRule taskExecutorRule = new InstantTaskExecutorRule();

    @Test
    public void newFeedViewLoadsSelectedFeedEvenWithCachedArticles() {
        assertInitialLoad(null, List.of(new Article(42)), true);
    }

    @Test
    public void restoredViewKeepsCachedArticlesWithoutReloading() {
        assertInitialLoad(mock(Bundle.class), List.of(new Article(42)), false);
    }

    @Test
    public void restoredViewReloadsWhenProcessDeathClearedArticles() {
        assertInitialLoad(mock(Bundle.class), List.of(), true);
    }

    private void assertInitialLoad(Bundle savedInstanceState, List<Article> cached, boolean shouldLoad) {
        Application application = mock(Application.class);
        SharedPreferences preferences = mock(SharedPreferences.class);
        when(application.getSharedPreferences(anyString(), anyInt())).thenReturn(preferences);
        when(preferences.getString("headline_mode", "HL_DEFAULT")).thenReturn("HL_DEFAULT");

        MasterActivity activity = mock(MasterActivity.class);
        when(activity.getApplicationContext()).thenReturn(application);
        Resources resources = mock(Resources.class);
        when(activity.getResources()).thenReturn(resources);
        when(resources.getDisplayMetrics()).thenReturn(new DisplayMetrics());
        when(activity.getTheme()).thenReturn(mock(Resources.Theme.class));

        LifecycleOwner owner = mock(LifecycleOwner.class);
        when(owner.getLifecycle()).thenReturn(new LifecycleRegistry(owner));
        HeadlinesFragment fragment = mock(HeadlinesFragment.class, CALLS_REAL_METHODS);
        doReturn(activity).when(fragment).getActivity();
        doReturn(owner).when(fragment).getViewLifecycleOwner();
        Context attachmentContext = activity;
        fragment.onAttach(attachmentContext);
        Feed selectedFeed = new Feed(7, "Selected feed", false);
        fragment.initialize(selectedFeed);

        ArticleModel model = mock(ArticleModel.class);
        when(model.getArticles()).thenReturn(new MutableLiveData<>(cached));
        when(model.getIsLoading()).thenReturn(new MutableLiveData<>(false));
        when(model.getLoadingProgress()).thenReturn(new MutableLiveData<>(0));
        when(model.getActive()).thenReturn(new MutableLiveData<>(null));
        when(model.getUpdatesData()).thenReturn(new MutableLiveData<>(0L));

        LayoutInflater inflater = mock(LayoutInflater.class);
        ViewGroup container = mock(ViewGroup.class);
        View view = mock(View.class);
        when(inflater.inflate(R.layout.fragment_headlines, container, false)).thenReturn(view);
        when(view.findViewById(R.id.headlines_swipe_container)).thenReturn(mock(SwipeRefreshLayout.class));
        when(view.findViewById(R.id.headlines_list)).thenReturn(mock(RecyclerView.class));

        try (MockedStatic<Application> app = mockStatic(Application.class);
             MockedConstruction<ViewModelProvider> providers = mockConstruction(ViewModelProvider.class,
                     (provider, context) -> when(provider.get(HeadlinesFragmentModel.class))
                             .thenReturn(mock(HeadlinesFragmentModel.class)));
             MockedConstruction<LinearLayoutManager> layouts = mockConstruction(LinearLayoutManager.class)) {
            app.when(Application::getArticles).thenReturn(cached);
            app.when(Application::getArticlesModel).thenReturn(model);

            fragment.onCreateView(inflater, container, savedInstanceState);

            if (shouldLoad) {
                verify(model).startLoading(false, selectedFeed, 0);
            } else {
                verify(model, never()).startLoading(anyBoolean(), any(Feed.class), anyInt());
            }
        }
    }
}
