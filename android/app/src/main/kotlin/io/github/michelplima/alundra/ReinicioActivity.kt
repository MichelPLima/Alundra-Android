package io.github.michelplima.alundra

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Process
import java.io.File

/** Reabre o jogo depois de uma troca no menu dele que só vale ao reiniciar. Roda em processo próprio (":reinicio"). */
class ReinicioActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(savedInstanceState != null) { finish(); return }
        val antigo = intent.getIntExtra(PROCESSO, 0)
        if(antigo > 0) Process.killProcess(antigo)
        esperar(antigo, 40)
    }

    /** O Android entregaria a partida nova ao processo antigo enquanto ele ainda está morrendo, e ela sumiria junto. */
    private fun esperar(antigo: Int, tentativas: Int) {
        val vivo = antigo > 0 && File("/proc/$antigo").exists()
        window.decorView.postDelayed({ if(vivo && tentativas > 0) esperar(antigo, tentativas - 1) else abrir() }, if(vivo) 50 else 300)
    }

    private fun abrir() {
        startActivity(Intent(this, GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }

    companion object { const val PROCESSO = "processo" }
}
