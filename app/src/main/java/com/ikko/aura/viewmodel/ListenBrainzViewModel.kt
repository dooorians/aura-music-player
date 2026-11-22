package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import com.ikko.aura.listenbrainz.ListenBrainz
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ListenBrainzViewModel @Inject constructor(val listenBrainz: ListenBrainz) : ViewModel()
