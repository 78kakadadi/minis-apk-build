package com.dsh.android.app

import android.content.Context
import com.dsh.android.core.ConfigRepository
import com.dsh.android.core.CryptoBox
import com.dsh.android.core.Logger
import com.dsh.android.core.Redactor
import com.dsh.android.core.SandboxGrantRepository
import com.dsh.android.core.SecretStore
import com.dsh.android.data.SandboxGrantRepositoryImpl
import com.dsh.android.data.SettingsRepositoryImpl
import com.dsh.android.sandbox.SandboxClient
import com.dsh.android.security.DefaultLogger
import com.dsh.android.security.FileLogSink
import com.dsh.android.security.KeystoreCryptoBox
import com.dsh.android.security.RedactorImpl
import com.dsh.android.security.SecretStoreImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideRedactor(): Redactor = RedactorImpl()

    @Provides
    @Singleton
    fun provideLogger(
        redactor: Redactor,
        @ApplicationContext context: Context
    ): Logger =
        DefaultLogger(redactor, FileLogSink(File(context.filesDir, "logs")))

    @Provides
    @Singleton
    fun provideCryptoBox(): CryptoBox = KeystoreCryptoBox()

    @Provides
    @Singleton
    fun provideSecretStore(
        cryptoBox: CryptoBox,
        @ApplicationContext context: Context
    ): SecretStore =
        SecretStoreImpl(File(context.filesDir, "secrets"), cryptoBox)

    @Provides
    @Singleton
    fun provideConfigRepository(
        @ApplicationContext context: Context
    ): ConfigRepository =
        SettingsRepositoryImpl(context)

    @Provides
    @Singleton
    fun provideSandboxGrantRepository(
        @ApplicationContext context: Context
    ): SandboxGrantRepository =
        SandboxGrantRepositoryImpl(context)

    @Provides
    @Singleton
    fun provideSandboxClient(
        @ApplicationContext context: Context,
        grantRepository: SandboxGrantRepository
    ): SandboxClient = SandboxClient(context, grantRepository)
}
