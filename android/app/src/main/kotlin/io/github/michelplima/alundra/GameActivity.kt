package io.github.michelplima.alundra

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.system.Os
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.RelativeLayout
import org.libsdl.app.SDLActivity
import java.io.File

/** O jogo: SDLActivity + controles de toque. O SDL cuida de vídeo, áudio, controle físico e pausa em segundo plano. */
class GameActivity : SDLActivity() {
    private var toque: ControlesDeToque? = null

    // O SDL3 vai estático dentro da libmain.so
    override fun getLibraries() = arrayOf("main")
    override fun getMainFunction() = "main"

    override fun getArguments(): Array<String> {
        val edicao = Disco.edicao(this) ?: Disco.Edicao.PTBR // sem disco, o motor mostra o erro
        return arrayOf("--no-launcher", "--renderer", "opengl", "--game", File(Arquivos.pasta(this), edicao.config).path,
            "--disc", Disco.cue(this, edicao).path) + linhas("args.txt")
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Idioma.aplicar(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // O motor guardava cada quadro para depuração: esperava a placa de vídeo e gastava 64 MB
        Os.setenv("PSX_DISPLAY_RING", "0", true)
        // Para desenvolvimento: env.txt (CHAVE=valor) e args.txt (um argumento por linha) na pasta de dados
        for(linha in linhas("env.txt")) if('=' in linha) Os.setenv(linha.substringBefore('=').trim(), linha.substringAfter('=').trim(), true)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val layout = mLayout ?: return // o SDL já mostrou o erro de carregamento
        toque = ControlesDeToque(this, ::abrirMenu, ::perguntarSaida).also {
            layout.addView(it, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT))
            it.mostrar(!temControleFisico())
        }
    }

    private fun linhas(nome: String) = File(Arquivos.pasta(this), nome).takeIf { it.isFile }?.readLines().orEmpty()
        .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus) telaCheia()
    }

    override fun onPause() {
        toque?.soltarTudo()
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy() // espera a thread do jogo terminar
        // O motor guarda estado global que a próxima partida não pode herdar. Os cartões já são gravados a cada escrita
        if(isFinishing) Process.killProcess(Process.myPid())
    }

    /** Chamado pelo motor (host_overlay.c) quando uma opção do menu do jogo pede para reiniciar. */
    @Suppress("unused")
    fun relaunch() = startActivity(Intent(this, ReinicioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .putExtra(ReinicioActivity.PROCESSO, Process.myPid()))

    // A orientação é a do manifesto; sem isto o SDL a troca conforme o tamanho da janela
    override fun setOrientationBis(w: Int, h: Int, resizable: Boolean, hint: String?) = Unit

    override fun dispatchKeyEvent(evento: KeyEvent): Boolean {
        val doControle = evento.isFromSource(InputDevice.SOURCE_GAMEPAD) || evento.isFromSource(InputDevice.SOURCE_JOYSTICK)
        // Em portáteis como o Odin, o Voltar físico vem do próprio controle. Só é do jogo se o controle o usa como Select
        val voltarEhSelect = doControle && evento.device?.hasKeys(KeyEvent.KEYCODE_BUTTON_SELECT)?.get(0) == false
        if(evento.keyCode == KeyEvent.KEYCODE_BACK && !voltarEhSelect) {
            // Voltar: toque curto abre o menu do jogo; segurar pergunta se quer sair
            if(evento.action == KeyEvent.ACTION_DOWN && evento.repeatCount == 0) evento.startTracking()
            if(evento.action == KeyEvent.ACTION_DOWN && evento.isLongPress) perguntarSaida()
            else if(evento.action == KeyEvent.ACTION_UP && !evento.isCanceled &&
                evento.eventTime - evento.downTime < 500) abrirMenu()
            return true
        }
        if(doControle) toque?.mostrar(false)
        return super.dispatchKeyEvent(evento)
    }

    override fun dispatchGenericMotionEvent(evento: MotionEvent): Boolean {
        if(evento.isFromSource(InputDevice.SOURCE_JOYSTICK) &&
            (Math.abs(evento.x) > .5f || Math.abs(evento.y) > .5f || evento.getAxisValue(MotionEvent.AXIS_HAT_X) != 0f ||
                evento.getAxisValue(MotionEvent.AXIS_HAT_Y) != 0f)) toque?.mostrar(false)
        return super.dispatchGenericMotionEvent(evento)
    }

    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        if(evento.actionMasked == MotionEvent.ACTION_DOWN && evento.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) &&
            !Ponte.menuAberto()) toque?.mostrar(true)
        return super.dispatchTouchEvent(evento)
    }

    /** O menu do motor abre com F10. */
    private fun abrirMenu() {
        onNativeKeyDown(KeyEvent.KEYCODE_F10)
        window.decorView.postDelayed({ onNativeKeyUp(KeyEvent.KEYCODE_F10) }, 50)
        if(toque?.visibility == View.VISIBLE) window.decorView.postDelayed(::esperarMenu, 150)
    }

    /** Com o menu aberto os toques são dele; os controles voltam quando ele fecha. */
    private fun esperarMenu() {
        val aberto = Ponte.menuAberto()
        toque?.mostrar(!aberto)
        if(aberto) window.decorView.postDelayed(::esperarMenu, 150)
    }

    private var perguntando = false

    private fun perguntarSaida() {
        if(perguntando) return
        perguntando = true
        toque?.soltarTudo()
        AlertDialog.Builder(this)
            .setTitle(R.string.sair_pergunta)
            .setMessage(R.string.sair_aviso)
            .setPositiveButton(R.string.sair) { _, _ -> nativeSendQuit() }
            .setNegativeButton(R.string.continuar, null)
            .setOnDismissListener { perguntando = false; telaCheia() }
            .show()
    }

    private fun temControleFisico() = InputDevice.getDeviceIds().any { id ->
        val d = InputDevice.getDevice(id)
        d != null && !d.isVirtual && d.supportsSource(InputDevice.SOURCE_GAMEPAD)
    }

    @Suppress("DEPRECATION") // WindowInsetsController só existe a partir do Android 11 (minSdk é 29)
    private fun telaCheia() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }
}
