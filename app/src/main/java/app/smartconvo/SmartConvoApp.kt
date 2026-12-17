package app.smartconvo

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class SmartConvoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        app.smartconvo.communities.CommunitiesEntry.init(this)
    }
}
