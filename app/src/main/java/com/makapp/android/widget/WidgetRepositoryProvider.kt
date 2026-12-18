package com.makapp.android.widget

import com.makapp.android.core.data.PersonalBudgetRepository
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.data.WalletRepository

interface WidgetRepositoryProvider {
    val socialRepository: SocialRepository
    val walletRepository: WalletRepository
    val personalBudgetRepository: PersonalBudgetRepository
}
