package app.smartconvo.communities

import android.app.Application
import androidx.compose.runtime.Composable
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.CommunitiesHost

/** Communities is not built into this APK (the default, offline-only build). Same API as the real module. */
object CommunitiesEntry {
    const val ENABLED = false
    fun init(app: Application) {}
    fun event(event: Event?) {}
    /** No account in the offline build: the app opens straight away. */
    @Composable fun StartGate(content: @Composable () -> Unit) = content()
    @Composable fun Screen(host: CommunitiesHost) {}
    @Composable fun AccountButton() {}
    @Composable fun StaffConsoleRow() {}
    @Composable fun AnswerFooter(vm: AppViewModel, question: String, answer: AnswerRecord) {}
}
