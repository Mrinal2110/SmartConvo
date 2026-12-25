package app.smartconvo

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class SmartConvoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The process that draws other people's PDFs has no rights and needs nothing from the app.
        if (android.os.Process.isIsolated()) return
        PDFBoxResourceLoader.init(applicationContext)
        app.smartconvo.ui.Brand.init(this)
        app.smartconvo.communities.CommunitiesEntry.init(this)
    }
}
