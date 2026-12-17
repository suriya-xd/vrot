package com.suriya.wellness.di

import android.content.Context
import com.suriya.wellness.BuildConfig
import com.suriya.wellness.reports.ReportSyncRunner
import com.suriya.wellness.reports.ReportSyncWorker
import com.suriya.wellness.reports.ReportsStore
import com.suriya.wellness.reports.SignInFlow
import com.suriya.wellness.reports.WorkspaceSetup
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.suriya.synccore.AuthManager
import dev.suriya.synccore.DeviceFlow
import dev.suriya.synccore.GitHubHttp
import dev.suriya.synccore.JGitBootstrap
import dev.suriya.synccore.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Named
import javax.inject.Singleton

/**
 * The optional GitHub reports. Nothing here touches the network or the Keystore until the owner
 * opens Settings → GitHub reports: these are created only when that screen or the sync asks.
 */
@Module
@InstallIn(SingletonComponent::class)
object ReportsModule {
    private const val APP_NAME = "Vrot"

    @Provides
    @Named(ReportSyncRunner.REPO_NAME)
    fun repoName(): String = BuildConfig.REPO_NAME

    @Provides
    @Singleton
    fun tokenStore(@ApplicationContext context: Context) = TokenStore(context, "vrot_github_tokens")

    @Provides
    @Singleton
    fun authManager(tokens: TokenStore, store: ReportsStore) =
        AuthManager(tokens, store, DeviceFlow(BuildConfig.GITHUB_CLIENT_ID))

    @Provides
    @Singleton
    fun gitHubHttp(auth: AuthManager) = GitHubHttp(token = { auth.accessToken() })

    @Provides
    @Singleton
    fun workspaceSetup(@ApplicationContext context: Context, http: GitHubHttp, auth: AuthManager, store: ReportsStore) =
        WorkspaceSetup(http, auth, store, JGitBootstrap(context.cacheDir), BuildConfig.REPO_NAME, appName = APP_NAME)

    /** The device-flow poll outlives the screen: the owner leaves for the browser to enter the code. */
    @Provides
    @Singleton
    fun signInFlow(@ApplicationContext context: Context, auth: AuthManager, store: ReportsStore) =
        SignInFlow(
            auth,
            onSignedIn = {
                store.clearProblem()
                // Signed in again after "Sign in needed": catch up at once.
                if (store.isEnabled() && store.workspace() != null) ReportSyncWorker.enqueue(context, now = true)
            },
            CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
}
