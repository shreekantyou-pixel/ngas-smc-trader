package com.ngas.smctrader.di

import androidx.lifecycle.ViewModel
import com.ngas.smctrader.viewmodel.TradingViewModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.lifecycle.ViewModelKey
import dagger.hilt.components.ActivityRetainedComponent
import dagger.multibindings.IntoMap

@Module
@InstallIn(ActivityRetainedComponent::class)
abstract class ViewModelModule {

    @Binds
    @IntoMap
    @ViewModelKey(TradingViewModel::class)
    abstract fun bindTradingViewModel(tradingViewModel: TradingViewModel): ViewModel
}

// HiltViewModel annotation for TradingViewModel
@HiltViewModel
class TradingViewModel @ViewModelInject constructor(
    private val repository: com.ngas.smctrader.repository.TradingRepository
) : androidx.lifecycle.ViewModel() {
    // The actual implementation is in viewmodel/TradingViewModel.kt
    // This is just for Hilt binding
}