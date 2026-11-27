package org.fox.ttrss;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsServiceConnection;
import androidx.core.content.FileProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.io.File;

public class CommonActivityTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void failedBrowserBindingDoesNotUnbind() {
        CommonActivity activity = mock(CommonActivity.class, CALLS_REAL_METHODS);
        activity.m_customTabServiceConnection = mock(CustomTabsServiceConnection.class);

        try (MockedStatic<CustomTabsClient> browser = mockStatic(CustomTabsClient.class)) {
            browser.when(() -> CustomTabsClient.bindCustomTabsService(
                    activity, "com.android.chrome", activity.m_customTabServiceConnection)).thenReturn(false);

            assertFalse(activity.bindCustomTabsService(null));
            activity.unbindCustomTabsService();

            browser.verify(() -> CustomTabsClient.bindCustomTabsService(
                    activity, "com.android.chrome", activity.m_customTabServiceConnection));
            verify(activity, never()).unbindService(activity.m_customTabServiceConnection);
        }
    }

    @Test
    public void acceptedBindingIsReleasedOnceEvenBeforeBrowserConnects() {
        CommonActivity activity = mock(CommonActivity.class, CALLS_REAL_METHODS);
        activity.m_customTabServiceConnection = mock(CustomTabsServiceConnection.class);

        try (MockedStatic<CustomTabsClient> browser = mockStatic(CustomTabsClient.class)) {
            browser.when(() -> CustomTabsClient.bindCustomTabsService(
                    activity, "example.browser", activity.m_customTabServiceConnection)).thenReturn(true);

            assertTrue(activity.bindCustomTabsService("example.browser"));
            assertNull(activity.m_customTabClient);
            activity.unbindCustomTabsService();
            activity.unbindCustomTabsService();

            verify(activity, times(1)).unbindService(activity.m_customTabServiceConnection);
        }
    }

    @Test
    public void browserClientIsClearedOnUnbind() {
        CommonActivity activity = mock(CommonActivity.class, CALLS_REAL_METHODS);
        activity.m_customTabServiceConnection = mock(CustomTabsServiceConnection.class);

        try (MockedStatic<CustomTabsClient> browser = mockStatic(CustomTabsClient.class)) {
            browser.when(() -> CustomTabsClient.bindCustomTabsService(
                    activity, "example.browser", activity.m_customTabServiceConnection)).thenReturn(true);
            assertTrue(activity.bindCustomTabsService("example.browser"));
            activity.m_customTabClient = mock(CustomTabsClient.class);

            activity.unbindCustomTabsService();

            assertNull(activity.m_customTabClient);
            verify(activity).unbindService(activity.m_customTabServiceConnection);
        }
    }

    @Test
    public void sharesImagesWithInstalledPackageAuthorityAndReadPermission() throws Exception {
        for (String packageName : new String[] {
                "org.fox.ttrss", "org.fox.ttrss.debug", "org.fox.ttrss.branch"
        }) {
            CommonActivity activity = mock(CommonActivity.class);
            File cache = temporaryFolder.newFolder();
            when(activity.getCacheDir()).thenReturn(cache);
            when(activity.getPackageName()).thenReturn(packageName);
            String url = "https://example.com/image.png";
            doCallRealMethod().when(activity).shareImageFromUri(url);

            RequestManager requests = mock(RequestManager.class);
            RequestBuilder<Bitmap> request = mock();
            when(requests.asBitmap()).thenReturn(request);
            when(request.load(url)).thenReturn(request);
            when(request.skipMemoryCache(false)).thenReturn(request);
            when(request.diskCacheStrategy(DiskCacheStrategy.ALL)).thenReturn(request);
            Uri shareUri = mock(Uri.class);
            File sharedFile = new File(new File(cache, "shared"), "shared.png");

            try (MockedStatic<Glide> glide = mockStatic(Glide.class);
                 MockedStatic<FileProvider> provider = mockStatic(FileProvider.class);
                 MockedConstruction<Intent> intents = mockConstruction(Intent.class)) {
                glide.when(() -> Glide.with(activity)).thenReturn(requests);
                provider.when(() -> FileProvider.getUriForFile(
                        activity, packageName + ".SharedFileProvider", sharedFile)).thenReturn(shareUri);

                activity.shareImageFromUri(url);
                ArgumentCaptor<CustomTarget<Bitmap>> target = ArgumentCaptor.captor();
                verify(request).into(target.capture());
                target.getValue().onResourceReady(mock(Bitmap.class), null);

                provider.verify(() -> FileProvider.getUriForFile(
                        activity, packageName + ".SharedFileProvider", sharedFile));
                Intent intent = intents.constructed().get(0);
                verify(intent).putExtra(Intent.EXTRA_STREAM, shareUri);
                verify(intent).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                verify(intent).setType("image/png");
                verify(activity).startActivity(intent);
            }
        }
    }
}
