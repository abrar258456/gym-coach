package com.company.gymme.widget

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Profile's "Add the widget" row. */
@HiltViewModel
class WidgetOfferViewModel @Inject constructor(private val widget: TodayWidget) : ViewModel() {
    val canAdd: Boolean = widget.canAdd
    fun add() = widget.add()
}
