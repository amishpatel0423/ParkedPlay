package com.parkedplay.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.parkedplay.AppGraph
import com.parkedplay.core.sources.Source
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Car-side source picker: recent sources added on the phone, plus the mirror (if running). */
class SourcePickerScreen(carContext: CarContext) : Screen(carContext) {

    init {
        lifecycleScope.launch {
            combine(AppGraph.settings.recents, AppGraph.mirror.active) { a, b -> a to b }.collect { invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        if (AppGraph.mirror.active.value) {
            list.addItem(row(Source.Mirror.title, "Experimental") { open(Source.Mirror) })
        } else {
            list.addItem(
                Row.Builder()
                    .setTitle("Mirror phone screen")
                    .addText("Start it from ParkedPlay on your phone first")
                    .build(),
            )
        }
        AppGraph.settings.recents.value.take(MAX_ROWS - 1).forEach { s ->
            list.addItem(row(s.title, kind(s)) { open(s) })
        }
        return ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle("Sources").setStartHeaderAction(Action.BACK).build())
            .setSingleList(list.build())
            .build()
    }

    private fun open(source: Source) {
        AppGraph.player.open(source)
        screenManager.pop()
    }

    private fun row(title: String, text: String, onClick: () -> Unit): Row =
        Row.Builder().setTitle(title).addText(text).setOnClickListener(onClick).build()

    private fun kind(s: Source): String = when (s) {
        is Source.MediaUrl -> "Video URL"
        is Source.WebPage -> "Web page"
        is Source.LocalFile -> "Local file"
        Source.Mirror -> "Mirror"
    }

    private companion object {
        const val MAX_ROWS = 6
    }
}
