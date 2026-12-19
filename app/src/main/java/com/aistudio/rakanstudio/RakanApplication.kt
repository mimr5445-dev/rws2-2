package com.aistudio.rakanstudio

import android.app.Application
import com.aistudio.rakanstudio.data.ConstitutionRepository
import com.aistudio.rakanstudio.data.MotionCatalogRepository
import com.aistudio.rakanstudio.data.local.LocalRepository
import com.aistudio.rakanstudio.data.local.RakanDatabase

class RakanApplication : Application() {
    lateinit var localRepository: LocalRepository
        private set
    lateinit var catalogRepository: MotionCatalogRepository
        private set
    lateinit var constitutionRepository: ConstitutionRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = RakanDatabase.getInstance(this)
        localRepository = LocalRepository(db)
        catalogRepository = MotionCatalogRepository(this)
        constitutionRepository = ConstitutionRepository(this)
    }
}
