package com.folenzo.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class FolenzoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The process that draws other people's PDFs has no rights and needs nothing from the app.
        if (android.os.Process.isIsolated()) return
        PDFBoxResourceLoader.init(applicationContext)
        com.folenzo.app.ui.Brand.init(this)
        com.folenzo.app.communities.CommunitiesEntry.init(this)
    }
}
