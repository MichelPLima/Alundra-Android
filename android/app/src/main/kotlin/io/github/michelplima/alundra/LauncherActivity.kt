package io.github.michelplima.alundra

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Spannable
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Tela inicial, no estilo da tela de título do jogo: importa o disco e o patch, abre o jogo, exporta o log e atualiza o app. As opções
 * do jogo ficam no menu do motor. As medidas são múltiplos de [u].
 */
class LauncherActivity : Activity() {
    private var u = 4
    private lateinit var titulo: TituloDePedra
    private lateinit var fala: TextView
    private lateinit var opcoes: List<Opcao>
    private lateinit var valorDisco: TextView
    private lateinit var valorControle: TextView
    private var escolhida = 0
    private var visivel = false
    private var teclaApertada = false
    private var ocupado = false

    private var nova: Atualizacao.Versao? = null

    private val jogar get() = opcoes[0]
    private val opcaoAtualizar get() = opcoes.last()

    private val controles = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) = atualizar()
        override fun onInputDeviceRemoved(id: Int) = atualizar()
        override fun onInputDeviceChanged(id: Int) {}
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Idioma.aplicar(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        montar()
        if(savedInstanceState == null) buscarVersao(true)
        escolher(if(Disco.estado(this) == Disco.Estado.PRONTO) 0 else 1)
    }

    override fun onConfigurationChanged(nova: Configuration) {
        super.onConfigurationChanged(nova)
        // Também acontece ao voltar do seletor de arquivos, se ele girou a tela: o aviso na caixa continua
        val aviso = fala.text.toString()
        montar()
        atualizar()
        escolher(escolhida)
        falar(aviso)
        titulo.animar(visivel)
    }

    override fun onResume() {
        super.onResume()
        visivel = true
        getSystemService(InputManager::class.java).registerInputDeviceListener(controles, null)
        atualizar()
        titulo.animar(true)
    }

    override fun onPause() {
        visivel = false
        teclaApertada = false
        titulo.animar(false)
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(controles)
        super.onPause()
    }

    override fun onWindowFocusChanged(temFoco: Boolean) {
        super.onWindowFocusChanged(temFoco)
        if(temFoco) telaCheia()
    }

    private fun telaCheia() {
        if(Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    /** Tamanho da janela, com as barras do sistema (que ficam escondidas). */
    private fun tamanho(): Point {
        if(Build.VERSION.SDK_INT >= 30) return windowManager.currentWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        @Suppress("DEPRECATION")
        return Point().also { windowManager.defaultDisplay.run { if(isInMultiWindowMode) getSize(it) else getRealSize(it) } }
    }

    private fun montar() {
        val tela = tamanho()
        // Pelo menos 230 x 400 "pixels" do desenho na tela
        u = max(1, minOf(tela.y / 230, tela.x / 400))

        fun janela(orientacao: Int) = LinearLayout(this).apply {
            orientation = orientacao
            background = Janela(u)
            setPadding(12 * u, 9 * u, 12 * u, 9 * u)
        }

        titulo = TituloDePedra(this)

        val menu = janela(LinearLayout.VERTICAL)
        opcoes = listOf<Pair<Int, () -> Unit>>(
            R.string.jogar to { jogarAgora() },
            R.string.importar to { abrirArquivo() },
            R.string.salvar_log to { salvarLog() },
            R.string.atualizar to { atualizarApp() },
        ).mapIndexed { i, (rotulo, acao) ->
            Opcao(this, u).apply {
                id = View.generateViewId()
                setText(rotulo)
                // Voltar à mesma opção (por exemplo, do seletor de arquivos) não apaga o aviso que está na caixa
                setOnFocusChangeListener { _, temFoco -> if(temFoco && i != escolhida) escolher(i) }
                setOnClickListener {
                    escolher(i)
                    acao()
                }
                menu.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, ALTURA_OPCAO * u))
            }
        }
        // O cursor dá a volta, como no jogo
        opcoes.last().nextFocusDownId = jogar.id
        jogar.nextFocusUpId = opcoes.last().id

        val estado = janela(LinearLayout.VERTICAL)
        fun linha(rotulo: Int): TextView {
            val linha = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            linha.addView(Texto(this, u).apply { setText(rotulo); setTextColor(Cores.APAGADO) },
                LinearLayout.LayoutParams(68 * u, WRAP_CONTENT))
            val valor = Texto(this, u)
            linha.addView(valor, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            estado.addView(linha, LinearLayout.LayoutParams(MATCH_PARENT, ALTURA_OPCAO * u))
            return valor
        }
        valorDisco = linha(R.string.estado_disco)
        valorControle = linha(R.string.estado_controle)
        linha(R.string.estado_versao).text = BuildConfig.VERSION_NAME

        val meio = LinearLayout(this)
        meio.addView(menu, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        meio.addView(estado, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = 4 * u })

        val dialogo = janela(LinearLayout.VERTICAL)
        fala = Texto(this, u).apply {
            setLines(3)
            gravity = Gravity.TOP
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        dialogo.addView(fala, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, 4 * u, 0, 6 * u)
        }
        fun largura(livre: Int) = minOf(livre - 8 * u, 440 * u)
        coluna.addView(titulo, LinearLayout.LayoutParams(MATCH_PARENT, (tela.y / u - ALTURA_RESTO).coerceIn(40, 110) * u).apply { bottomMargin = 4 * u })
        coluna.addView(meio, LinearLayout.LayoutParams(largura(tela.x), WRAP_CONTENT))
        coluna.addView(dialogo, LinearLayout.LayoutParams(largura(tela.x), WRAP_CONTENT).apply { topMargin = 4 * u })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            isFocusable = false
            setOnApplyWindowInsetsListener { v, bordas ->
                val corte = bordas.displayCutout
                @Suppress("DEPRECATION")
                v.setPadding(max(bordas.systemWindowInsetLeft, corte?.safeInsetLeft ?: 0), max(bordas.systemWindowInsetTop, corte?.safeInsetTop ?: 0),
                    max(bordas.systemWindowInsetRight, corte?.safeInsetRight ?: 0), max(bordas.systemWindowInsetBottom, corte?.safeInsetBottom ?: 0))
                // O furo da câmera tira largura das janelas
                for(janela in listOf(meio, dialogo)) {
                    janela.layoutParams.width = largura(tela.x - v.paddingLeft - v.paddingRight)
                    janela.requestLayout()
                }
                bordas
            }
            addView(coluna)
            // Do toque para o controle, o cursor continua onde estava
            viewTreeObserver.addOnTouchModeChangeListener { toque -> if(!toque) opcoes[escolhida].requestFocus() }
        })
        telaCheia()
    }

    private fun atualizar() {
        val estado = Disco.estado(this)
        jogar.isEnabled = estado == Disco.Estado.PRONTO && !ocupado
        opcoes.drop(1).forEach { it.isEnabled = !ocupado }
        opcaoAtualizar.setText(if(nova == null) R.string.atualizar else R.string.atualizar_agora)
        valorDisco.setText(when(estado) {
            Disco.Estado.PRONTO -> R.string.disco_pronto
            Disco.Estado.FALTA_PATCH -> R.string.disco_falta_patch
            Disco.Estado.FALTA -> R.string.disco_falta
        })
        valorDisco.setTextColor(if(estado == Disco.Estado.PRONTO) Cores.CREME else Cores.DOURADO)
        val temControle = InputDevice.getDeviceIds().any { id ->
            InputDevice.getDevice(id)?.let { !it.isVirtual && it.supportsSource(InputDevice.SOURCE_GAMEPAD) } == true
        }
        valorControle.setText(if(temControle) R.string.controle_fisico else R.string.controle_toque)
    }

    /** Põe o cursor na opção [i] e a explica na caixa de diálogo. */
    private fun escolher(i: Int) {
        escolhida = i
        opcoes.forEachIndexed { n, o -> o.isActivated = n == i }
        opcoes[i].requestFocus()
        if(ocupado) return
        nova?.takeIf { i == opcoes.lastIndex }?.let { return falar(getString(R.string.atualizar_ha, it.nome, emMega(it))) }
        falar(getString(when(i) {
            0 -> R.string.sobre_jogar
            1 -> if(Disco.estado(this) == Disco.Estado.FALTA_PATCH) R.string.sobre_patch else R.string.sobre_importar
            opcoes.lastIndex -> R.string.sobre_atualizar
            else -> R.string.sobre_log
        }))
    }

    /** Escreve letra por letra, como os diálogos do jogo. O texto já entra inteiro, para a leitura de tela e a quebra de linha. */
    private fun falar(texto: String) {
        if(fala.text.toString() == texto) return
        fala.setText(texto, TextView.BufferType.SPANNABLE)
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()) return
        val alvo = fala
        val trecho = alvo.text as Spannable
        val oculto = ForegroundColorSpan(Color.TRANSPARENT)
        trecho.setSpan(oculto, 0, trecho.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        alvo.post(object : Runnable {
            var n = 0
            override fun run() {
                if(alvo.text !== trecho) return
                n += 2
                if(n >= trecho.length) return trecho.removeSpan(oculto)
                trecho.setSpan(oculto, n, trecho.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                alvo.postDelayed(this, 16)
            }
        })
    }

    /** No jogo quem confirma é o botão da direita, e no Android é o de baixo: aqui os dois confirmam, e o Start também. */
    override fun dispatchKeyEvent(evento: KeyEvent): Boolean {
        when(evento.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START -> {}
            else -> return super.dispatchKeyEvent(evento)
        }
        val opcao = opcoes[escolhida]
        if(evento.action == KeyEvent.ACTION_DOWN) {
            if(evento.repeatCount == 0) teclaApertada = true
        } else if(teclaApertada) {
            // Só vale se o botão também foi apertado aqui, e não na tela de onde se voltou
            teclaApertada = false
            if(!evento.isCanceled && opcao.isEnabled) opcao.performClick()
        }
        return true
    }

    private fun jogarAgora() {
        val erro = try {
            Arquivos.instalarDados(this)
            Arquivos.prepararPartida(this)
            null
        } catch(e: Exception) { e }
        if(erro == null) startActivity(Intent(this, GameActivity::class.java))
        else falar(getString(R.string.erro_arquivo, erro.message ?: erro.javaClass.simpleName))
    }

    /** Pergunta ao GitHub se há versão nova. A busca feita ao abrir o app é calada: só fala se houver. */
    private fun buscarVersao(calada: Boolean) {
        if(!calada) {
            ocupado = true
            atualizar()
            falar(getString(R.string.atualizar_buscando))
        }
        thread {
            val achada = runCatching { Atualizacao.procurar() }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                if(!calada) ocupado = false
                nova = achada.getOrNull() ?: nova
                atualizar()
                val v = nova
                if(v != null) { if(!ocupado) falar(getString(R.string.atualizar_ha, v.nome, emMega(v))) }
                else if(!calada) falar(getString(if(achada.isSuccess) R.string.atualizar_em_dia else R.string.atualizar_sem_rede))
            }
        }
    }

    private fun emMega(v: Atualizacao.Versao) = ((v.tamanho + 999_999) / 1_000_000).toInt()

    private fun atualizarApp() {
        val v = nova ?: return buscarVersao(false)
        ocupado = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        atualizar()
        fala.text = getString(R.string.atualizar_baixando, 0)
        thread {
            var ultimo = 0
            val apk = runCatching {
                Atualizacao.baixar(this, v) { porcento ->
                    if(porcento != ultimo) {
                        ultimo = porcento
                        runOnUiThread { if(ocupado) fala.text = getString(R.string.atualizar_baixando, porcento) }
                    }
                }
            }
            val pronta = apk.mapCatching { arquivo ->
                runOnUiThread { fala.text = getString(R.string.atualizar_confirme) }
                Atualizacao.instalar(this, arquivo) { aviso -> falar(getString(aviso)) }
            }
            runOnUiThread {
                ocupado = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                atualizar()
                pronta.exceptionOrNull()?.let {
                    falar(getString((it as? Atualizacao.Falha)?.mensagem ?: if(apk.isFailure) R.string.atualizar_sem_rede else R.string.atualizar_falhou))
                }
            }
        }
    }

    private fun abrirArquivo() = startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PEDIDO_DISCO)

    private fun salvarLog() {
        if(!Arquivos.log(this).isFile) return falar(getString(R.string.sem_log))
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/plain").putExtra(Intent.EXTRA_TITLE, "alundra-android-log.txt"), PEDIDO_LOG)
    }

    @Deprecated("API antiga da plataforma; evita depender do AndroidX só por isto")
    override fun onActivityResult(pedido: Int, resultado: Int, dados: Intent?) {
        super.onActivityResult(pedido, resultado, dados)
        val uri = dados?.data
        if(resultado != RESULT_OK || uri == null || ocupado) return
        ocupado = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        atualizar()
        thread {
            val texto = try {
                getString(if(pedido == PEDIDO_DISCO) Disco.importar(this, uri, ::progresso) else copiarLog(uri))
            } catch(e: Exception) {
                getString(R.string.erro_arquivo, e.message ?: e.javaClass.simpleName)
            }
            runOnUiThread {
                ocupado = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                atualizar()
                // Com o disco no lugar, o próximo passo é jogar
                if(pedido == PEDIDO_DISCO && jogar.isEnabled) escolher(0)
                falar(texto)
            }
        }
    }

    @Volatile private var ultimo = -1

    /** De 0 a 1000. Vem da thread que importa. */
    private fun progresso(milesimos: Int) {
        val porcento = (milesimos / 10).coerceIn(0, 100)
        if(porcento == ultimo) return
        ultimo = porcento
        runOnUiThread { if(ocupado) fala.text = getString(R.string.importando, porcento) }
    }

    private fun copiarLog(uri: Uri): Int {
        contentResolver.openOutputStream(uri)!!.use { s -> Arquivos.log(this).inputStream().use { it.copyTo(s) } }
        return R.string.log_ok
    }

    private companion object {
        const val PEDIDO_DISCO = 1
        const val PEDIDO_LOG = 2
        const val ALTURA_OPCAO = 20
        /** Tudo menos o título: janelas, caixa de diálogo e margens. */
        const val ALTURA_RESTO = 170
    }
}
