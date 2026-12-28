package com.psi.proofmewrong

import android.app.Application
import com.psi.proofmewrong.data.PsiDatabase
import com.psi.proofmewrong.data.PsiRepository
import com.psi.proofmewrong.p2p.P2pArenaNode

class PsiApplication : Application() {
    val database: PsiDatabase by lazy { PsiDatabase.getInstance(this) }
    val repository: PsiRepository by lazy { PsiRepository(database.trialDao()) }
    val p2pNode: P2pArenaNode by lazy { P2pArenaNode(this) }
}
