package org.valkemon.black

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class GameView(context: Context) : View(context) {

    companion object { const val DURACAO_PASSO = 0.26f; const val DURACAO_CORRIDA = 0.14f }

    // ---------- Estado geral ----------
    enum class Tela { TITULO, MUNDO, MENU, TIME, BATALHA }

    private var tela = Tela.TITULO
    private val prefs = context.getSharedPreferences("valkemon_save", Context.MODE_PRIVATE)

    // Jogador
    private var px = 11; private var py = 12          // tile atual
    private var tx = 11; private var ty = 12          // tile de destino
    private var progresso = 1f                        // 0..1 andando
    private var direcao = 2                           // 0 cima,1 dir,2 baixo,3 esq
    private var passoAnim = 0f
    private val time = mutableListOf<Valkemon>()
    private var valkballs = 5
    private var dinheiro = 3000

    // Diálogo (fila de mensagens com ação opcional ao fechar)
    private val dialogo = ArrayDeque<Pair<String, (() -> Unit)?>>()

    // Menus
    private var cursorMenu = 0
    private var cursorTitulo = 0
    private val opcoesMenu = listOf("Valkédex", "Valkemons", "Mochila", "Salvar", "Fechar")

    // Batalha
    private var inimigo: Valkemon? = null
    private var ativo = 0
    private var faseBatalha = 0          // 0 menu principal, 1 golpes, 2 mensagens
    private var cursorBatalha = 0
    private var tremerInimigo = 0f
    private var tremerJogador = 0f
    private var entradaBatalha = 0f
    private val vistos = mutableSetOf<Int>()

    // Controles
    private var direcaoSegurada = -1
    private var dpadPointer = -1
    private val rectA = RectF(); private val rectB = RectF(); private val rectStart = RectF()
    private var dpadCx = 0f; private var dpadCy = 0f; private var dpadR = 0f
    private var aPressionado = false; private var bPressionado = false; private var bPointer = -1

    // Tempo
    private var ultimoFrame = System.nanoTime()
    private var relogio = 0f

    // Pintura
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val path = Path()
    private var u = 1f   // unidade = 1% da altura

    // Sprite do jogador: 6 colunas x 4 linhas (linha 0 cima-dir, 1 baixo-esq, 2 baixo-esq alt, 3 cima-esq)
    private val spriteJogador: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.player,
        BitmapFactory.Options().apply { inScaled = false })
    private val quadroW = spriteJogador.width / 6
    private val quadroH = spriteJogador.height / 4
    private val pSprite = Paint(Paint.FILTER_BITMAP_FLAG)
    private val srcR = Rect(); private val dstR = RectF()

    // Sprites dos Valkemons (folha 6x4, mesma grade do personagem). id da espécie -> bitmap
    private val spritesValk: Map<Int, Bitmap> = mapOf(
        0 to carregarBmp(R.drawable.ignivar)
    )
    private fun carregarBmp(id: Int): Bitmap =
        BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })

    // Valkemon que segue o jogador (primeiro do time)
    private var fpx = 11; private var fpy = 12; private var ftx = 11; private var fty = 12
    private var fdir = 2

    init { carregar() }

    // =====================================================================
    // Loop
    // =====================================================================
    override fun onDraw(c: Canvas) {
        val agora = System.nanoTime()
        val dt = min(0.05f, (agora - ultimoFrame) / 1e9f)
        ultimoFrame = agora
        relogio += dt
        u = height / 100f
        atualizar(dt)

        when (tela) {
            Tela.TITULO -> desenharTitulo(c)
            Tela.MUNDO, Tela.MENU, Tela.TIME -> {
                desenharMundo(c)
                if (tela == Tela.MENU) desenharMenu(c)
                if (tela == Tela.TIME) desenharTime(c)
            }
            Tela.BATALHA -> desenharBatalha(c)
        }
        if (dialogo.isNotEmpty()) desenharCaixaTexto(c, dialogo.first().first)
        desenharControles(c)
        postInvalidateOnAnimation()
    }

    private fun atualizar(dt: Float) {
        tremerInimigo = max(0f, tremerInimigo - dt)
        tremerJogador = max(0f, tremerJogador - dt)
        entradaBatalha = min(1f, entradaBatalha + dt * 2f)

        if (tela != Tela.MUNDO) return
        if (progresso < 1f) {
            val dur = if (bPressionado) DURACAO_CORRIDA else DURACAO_PASSO   // B segurado = correr
            progresso += dt / dur
            passoAnim += dt / dur * 2f   // 2 quadros de caminhada por tile
            if (progresso >= 1f) {
                val sobra = progresso - 1f
                progresso = 1f
                px = tx; py = ty
                aoTerminarPasso()
                // continua andando sem parar entre um tile e outro
                if (tela == Tela.MUNDO && direcaoSegurada >= 0 && dialogo.isEmpty()) {
                    tentarAndar(direcaoSegurada)
                    if (progresso < 1f) progresso = sobra
                }
            }
        } else if (direcaoSegurada >= 0 && dialogo.isEmpty()) {
            tentarAndar(direcaoSegurada)
        } else {
            passoAnim = 0f
        }
    }

    private fun tentarAndar(d: Int) {
        direcao = d
        val (dx, dy) = when (d) { 0 -> 0 to -1; 1 -> 1 to 0; 2 -> 0 to 1; else -> -1 to 0 }
        val nx = px + dx; val ny = py + dy
        when (Mapa.tile(nx, ny)) {
            'c' -> { curar(); return }
            'm' -> { loja(); return }
            'h' -> { falar("É a sua casa. Sua mãe está dormindo."); return }
            'B' -> { falar("CIDADE AURORA", "Ao norte: Rota 1."); return }
        }
        if (Mapa.bloqueado(nx, ny) || npcs.any { it.x == nx && it.y == ny }) return
        fpx = ftx; fpy = fty; ftx = px; fty = py
        if (ftx != fpx || fty != fpy) fdir = direcaoDe(ftx - fpx, fty - fpy)
        tx = nx; ty = ny; progresso = 0f
    }

    private fun direcaoDe(dx: Int, dy: Int) = when {
        dy < 0 -> 0; dx > 0 -> 1; dy > 0 -> 2; else -> 3
    }

    private fun reposicionarSeguidor() { fpx = px; fpy = py; ftx = px; fty = py }

    private fun aoTerminarPasso() {
        if (Mapa.tile(px, py) == '"' && Random.nextFloat() < 0.12f && time.any { it.hp > 0 }) {
            iniciarBatalha()
        }
    }

    // =====================================================================
    // Ações do mundo
    // =====================================================================
    private fun falar(vararg linhas: String, depois: (() -> Unit)? = null) {
        linhas.forEachIndexed { i, s -> dialogo.addLast(s to if (i == linhas.lastIndex) depois else null) }
    }

    private fun curar() {
        time.forEach { it.hp = it.hpMax }
        falar("Bem-vindo ao Centro Valk!", "...", "Seus Valkemons estão totalmente curados!")
    }

    private fun loja() {
        if (dinheiro >= 1000) {
            dinheiro -= 1000; valkballs += 5
            falar("Loja Valk: Comprou 5 Valkballs por $1000!", "Dinheiro: $$dinheiro  Valkballs: $valkballs")
        } else falar("Loja Valk: Você não tem dinheiro suficiente.", "Cada pacote de 5 Valkballs custa $1000.")
    }

    private fun interagir() {
        val (dx, dy) = when (direcao) { 0 -> 0 to -1; 1 -> 1 to 0; 2 -> 0 to 1; else -> -1 to 0 }
        val npc = npcs.firstOrNull { it.x == px + dx && it.y == py + dy }
        if (npc != null) { falar(*npc.falas.toTypedArray()); return }
        when (Mapa.tile(px + dx, py + dy)) {
            'B' -> falar("CIDADE AURORA", "Ao norte: Rota 1.")
            '~' -> falar("A água está calma e brilhante.")
        }
    }

    // =====================================================================
    // Batalha
    // =====================================================================
    private fun iniciarBatalha() {
        val nivelMedio = max(2, time.maxOf { it.nivel } - Random.nextInt(0, 3))
        val esp = Dex.especies[Dex.selvagensRota.random()]
        inimigo = Valkemon(esp, max(2, nivelMedio + Random.nextInt(-1, 2)))
        vistos.add(esp.id)
        ativo = time.indexOfFirst { it.hp > 0 }
        tela = Tela.BATALHA
        faseBatalha = 2
        cursorBatalha = 0
        entradaBatalha = 0f
        direcaoSegurada = -1
        falar("Um ${esp.nome} selvagem apareceu!", "Vai, ${time[ativo].nome}!") { faseBatalha = 0 }
    }

    private fun usarGolpe(i: Int) {
        val eu = time[ativo]; val ele = inimigo ?: return
        faseBatalha = 2
        val g = eu.especie.golpes[i]
        val (dano, mult) = eu.danoContra(ele, g)
        dialogo.addLast("${eu.nome} usou ${g.nome}!" to {
            ele.hp = max(0, ele.hp - dano); tremerInimigo = 0.4f
        })
        efetividade(mult)
        if (ele.hp - dano <= 0) {
            vitoria(ele)
        } else turnoInimigo()
    }

    private fun efetividade(mult: Float) {
        if (mult > 1f) dialogo.addLast("Foi super efetivo!" to null)
        if (mult < 1f) dialogo.addLast("Não foi muito efetivo..." to null)
    }

    private fun turnoInimigo() {
        val eu = time[ativo]; val ele = inimigo ?: return
        val g = ele.especie.golpes.random()
        val (dano, mult) = ele.danoContra(eu, g)
        dialogo.addLast("${ele.nome} selvagem usou ${g.nome}!" to {
            eu.hp = max(0, eu.hp - dano); tremerJogador = 0.4f
        })
        efetividade(mult)
        if (eu.hp - dano <= 0) {
            dialogo.addLast("${eu.nome} desmaiou!" to { trocarOuPerder() })
        } else {
            dialogo.addLast("O que ${eu.nome} vai fazer?" to { faseBatalha = 0 })
        }
    }

    private fun trocarOuPerder() {
        val prox = time.indexOfFirst { it.hp > 0 }
        if (prox >= 0) {
            ativo = prox
            dialogo.addFirst("Vai, ${time[ativo].nome}!" to { faseBatalha = 0 })
        } else {
            dialogo.addFirst("Você não tem mais Valkemons em condição de lutar!" to null)
            dialogo.addLast("Você correu de volta para o Centro Valk..." to {
                dinheiro = max(0, dinheiro - 500)
                time.forEach { it.hp = it.hpMax }
                px = 5; py = 12; tx = px; ty = py; progresso = 1f; direcao = 0; reposicionarSeguidor()
                tela = Tela.MUNDO; inimigo = null
            })
        }
    }

    private fun vitoria(ele: Valkemon) {
        val xp = ele.nivel * 12
        dialogo.addLast("${ele.nome} selvagem desmaiou!" to null)
        dialogo.addLast("${time[ativo].nome} ganhou $xp de XP!" to {
            val eu = time[ativo]
            if (eu.ganharXp(xp)) {
                dialogo.addFirst("${eu.nome} subiu para o nível ${eu.nivel}!" to null)
            }
        })
        dialogo.addLast("+$${ele.nivel * 20}" to {
            dinheiro += ele.nivel * 20
            terminarBatalha()
        })
    }

    private fun jogarValkball() {
        val ele = inimigo ?: return
        if (valkballs <= 0) { falar("Você não tem Valkballs!") { faseBatalha = 0 }; faseBatalha = 2; return }
        valkballs--
        faseBatalha = 2
        val chance = (1f - 0.75f * ele.hp / ele.hpMax.toFloat()) * 0.85f + 0.1f
        dialogo.addLast("Você jogou uma Valkball!" to null)
        dialogo.addLast("..." to null)
        if (Random.nextFloat() < chance) {
            dialogo.addLast("Pegou! ${ele.nome} foi capturado!" to {
                if (time.size < 6) {
                    time.add(ele)
                    dialogo.addFirst("${ele.nome} entrou para o seu time." to { terminarBatalha() })
                } else {
                    dialogo.addFirst("Seu time está cheio. ${ele.nome} foi solto." to { terminarBatalha() })
                }
            })
        } else {
            dialogo.addLast("Ah não! ${ele.nome} escapou da Valkball!" to null)
            turnoInimigo()
        }
    }

    private fun fugir() {
        faseBatalha = 2
        if (Random.nextFloat() < 0.8f) falar("Você fugiu em segurança!") { terminarBatalha() }
        else { dialogo.addLast("Não conseguiu fugir!" to null); turnoInimigo() }
    }

    private fun terminarBatalha() {
        inimigo = null
        tela = Tela.MUNDO
        if (ativo > 0) { val v = time.removeAt(ativo); time.add(0, v); ativo = 0 }
    }

    // =====================================================================
    // Botões
    // =====================================================================
    private fun botaoA() {
        if (dialogo.isNotEmpty()) {
            val (_, acao) = dialogo.removeFirst()
            acao?.invoke()
            return
        }
        when (tela) {
            Tela.TITULO -> escolherInicial()
            Tela.MUNDO -> if (progresso >= 1f) interagir()
            Tela.MENU -> when (cursorMenu) {
                0 -> falar("Valkédex: vistos ${vistos.size} de ${Dex.especies.size}.",
                    "Capturados: ${time.map { it.especie.id }.toSet().size}.")
                1 -> tela = Tela.TIME
                2 -> falar("Mochila:", "Valkballs x$valkballs", "Dinheiro: $$dinheiro")
                3 -> salvar(false)
                else -> tela = Tela.MUNDO
            }
            Tela.TIME -> tela = Tela.MENU
            Tela.BATALHA -> when (faseBatalha) {
                0 -> when (cursorBatalha) {
                    0 -> { faseBatalha = 1; cursorBatalha = 0 }
                    1 -> jogarValkball()
                    2 -> { faseBatalha = 2; falar("Seu time:", *time.map { "${it.nome} Nv${it.nivel}  ${it.hp}/${it.hpMax}" }.toTypedArray()) { faseBatalha = 0 } }
                    else -> fugir()
                }
                1 -> { val n = time[ativo].especie.golpes.size; if (cursorBatalha < n) usarGolpe(cursorBatalha) }
            }
        }
    }

    private fun botaoB() {
        if (dialogo.isNotEmpty()) { botaoA(); return }
        when (tela) {
            Tela.MENU -> tela = Tela.MUNDO
            Tela.TIME -> tela = Tela.MENU
            Tela.BATALHA -> if (faseBatalha == 1) { faseBatalha = 0; cursorBatalha = 0 }
            else -> {}
        }
    }

    private fun botaoStart() {
        if (dialogo.isNotEmpty()) return
        when (tela) {
            Tela.MUNDO -> if (progresso >= 1f) { tela = Tela.MENU; cursorMenu = 0 }
            Tela.MENU, Tela.TIME -> tela = Tela.MUNDO
            else -> {}
        }
    }

    private fun direcaoMenu(d: Int) {
        if (dialogo.isNotEmpty()) return
        when (tela) {
            Tela.TITULO -> { if (d == 1) cursorTitulo = (cursorTitulo + 1) % 3; if (d == 3) cursorTitulo = (cursorTitulo + 2) % 3 }
            Tela.MENU -> { if (d == 2) cursorMenu = (cursorMenu + 1) % opcoesMenu.size; if (d == 0) cursorMenu = (cursorMenu + opcoesMenu.size - 1) % opcoesMenu.size }
            Tela.BATALHA -> {
                val max = if (faseBatalha == 1) time[ativo].especie.golpes.size else 4
                when (d) {
                    1 -> if (cursorBatalha % 2 == 0 && cursorBatalha + 1 < max) cursorBatalha++
                    3 -> if (cursorBatalha % 2 == 1) cursorBatalha--
                    2 -> if (cursorBatalha + 2 < max) cursorBatalha += 2
                    0 -> if (cursorBatalha >= 2) cursorBatalha -= 2
                }
            }
            else -> {}
        }
    }

    private fun escolherInicial() {
        val esp = Dex.especies[cursorTitulo]
        time.clear(); time.add(Valkemon(esp, 5))
        vistos.add(esp.id)
        tela = Tela.MUNDO
        falar("Você escolheu ${esp.nome}!", "Bem-vindo ao mundo de Valkemon Black!",
            "Use o direcional para andar, A para falar e MENU para abrir o menu.",
            "Vá ao mato ao norte para encontrar Valkemons selvagens.")
    }

    // =====================================================================
    // Toque
    // =====================================================================
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(i); val y = e.getY(i)
                when {
                    hypot(x - dpadCx, y - dpadCy) < dpadR * 1.4f -> {
                        dpadPointer = e.getPointerId(i)
                        atualizarDpad(x, y, true)
                    }
                    rectA.contains(x, y) -> { aPressionado = true; botaoA() }
                    rectB.contains(x, y) -> { bPressionado = true; bPointer = e.getPointerId(i); botaoB() }
                    rectStart.contains(x, y) -> botaoStart()
                    tela == Tela.TITULO && dialogo.isEmpty() -> {
                        // tocar direto no Valkemon inicial
                        val col = (x / (width / 3f)).toInt().coerceIn(0, 2)
                        if (y > height * 0.3f && y < height * 0.75f) {
                            if (col == cursorTitulo) escolherInicial() else cursorTitulo = col
                        }
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (k in 0 until e.pointerCount) if (e.getPointerId(k) == dpadPointer) atualizarDpad(e.getX(k), e.getY(k), false)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dpadPointer = -1; direcaoSegurada = -1
                aPressionado = false; bPressionado = false; bPointer = -1
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(i)
                if (id == dpadPointer) { dpadPointer = -1; direcaoSegurada = -1 }
                else if (id == bPointer) { bPressionado = false; bPointer = -1 }
                else aPressionado = false
            }
        }
        return true
    }

    /** O direcional é diagonal, igual à grade isométrica. */
    private fun atualizarDpad(x: Float, y: Float, novo: Boolean) {
        val dx = x - dpadCx; val dy = y - dpadCy
        if (hypot(dx, dy) < dpadR * 0.2f) { direcaoSegurada = -1; return }
        val d = when {
            dx >= 0 && dy < 0 -> 0   // cima-direita
            dx >= 0 && dy >= 0 -> 1  // baixo-direita
            dx < 0 && dy >= 0 -> 2   // baixo-esquerda
            else -> 3                // cima-esquerda
        }
        if (tela == Tela.MUNDO) {
            direcaoSegurada = d
        } else if (novo || d != direcaoSegurada) {
            direcaoSegurada = d
            // nos menus usa as direções "de tela"
            val dTela = if (abs(dx) > abs(dy)) (if (dx > 0) 1 else 3) else (if (dy > 0) 2 else 0)
            direcaoMenu(dTela)
        }
    }

    // =====================================================================
    // Desenho: mundo isométrico
    // =====================================================================
    private var tw = 0f; private var th = 0f; private var camX = 0f; private var camY = 0f

    private fun isoX(x: Float, y: Float) = (x - y) * tw / 2f + camX
    private fun isoY(x: Float, y: Float) = (x + y) * th / 2f + camY

    private fun desenharMundo(c: Canvas) {
        tw = height / 6.5f; th = tw / 2f
        val jx = px + (tx - px) * progresso
        val jy = py + (ty - py) * progresso
        camX = width / 2f - (jx - jy) * tw / 2f
        camY = height / 2f - (jx + jy) * th / 2f

        c.drawColor(0xFF2E6B2E.toInt())

        // chão
        for (y in 0 until Mapa.altura) for (x in 0 until Mapa.largura) desenharChao(c, x, y)

        // objetos por profundidade
        val profJogador = max(px + py, tx + ty)
        for (s in 0..(Mapa.largura + Mapa.altura)) {
            for (x in 0 until Mapa.largura) {
                val y = s - x
                if (y !in 0 until Mapa.altura) continue
                desenharObjeto(c, x, y)
                npcs.filter { it.x == x && it.y == y }.forEach { n ->
                    desenharPessoa(c, isoX(x.toFloat(), y.toFloat()), isoY(x.toFloat(), y.toFloat()),
                        n.corCabelo, n.corRoupa, 2, 0f, false)
                }
            }
            val fx = fpx + (ftx - fpx) * progresso; val fy = fpy + (fty - fpy) * progresso
            if (s == max(fpx + fpy, ftx + fty) && time.isNotEmpty() && !(ftx == px && fty == py && fpx == ftx && fpy == fty)) {
                desenharSeguidor(c, isoX(fx, fy), isoY(fx, fy))
            }
            if (s == profJogador) {
                desenharJogador(c, isoX(jx, jy), isoY(jx, jy))
                // mato alto cobre as pernas
                if (Mapa.tile(tx, ty) == '"' && progresso > 0.5f || Mapa.tile(px, py) == '"' && progresso >= 1f) {
                    desenharTufos(c, isoX(jx, jy), isoY(jx, jy), true)
                }
            }
        }

        // placa com nome do lugar
        val lugar = if (py <= 7) "Rota 1" else "Cidade Aurora"
        val r = RectF(2 * u, 2 * u, 2 * u + 45 * u, 13 * u)
        caixa(c, r)
        desenharValkball(c, r.left + 5.5f * u, r.centerY(), 3.6f * u)
        texto.textSize = 5.5f * u; texto.color = Color.WHITE; texto.textAlign = Paint.Align.LEFT
        c.drawText(lugar, r.left + 11 * u, r.centerY() + 2 * u, texto)
    }

    private fun losango(cx: Float, cy: Float, w: Float, h: Float) {
        path.reset()
        path.moveTo(cx, cy - h / 2); path.lineTo(cx + w / 2, cy)
        path.lineTo(cx, cy + h / 2); path.lineTo(cx - w / 2, cy); path.close()
    }

    private fun desenharChao(c: Canvas, x: Int, y: Int) {
        val cx = isoX(x.toFloat(), y.toFloat()); val cy = isoY(x.toFloat(), y.toFloat())
        if (cx < -tw || cx > width + tw || cy < -tw || cy > height + tw) return
        val t = Mapa.tile(x, y)
        val xadrez = (x + y) % 2 == 0
        val cor = when (t) {
            ',' -> if (xadrez) 0xFFB8B8C4.toInt() else 0xFFAEAEBC.toInt()
            '~' -> if (xadrez) 0xFF2F7FD8.toInt() else 0xFF2B76CC.toInt()
            'D' -> 0xFFB7864A.toInt()
            '"' -> if (xadrez) 0xFF3E9E3A.toInt() else 0xFF3A9636.toInt()
            else -> if (xadrez) 0xFF6CC452.toInt() else 0xFF64BC4B.toInt()
        }
        losango(cx, cy, tw + 1, th + 1)
        p.style = Paint.Style.FILL; p.color = cor
        c.drawPath(path, p)

        when (t) {
            ',' -> { // juntas das pedras
                p.color = 0x22000000; p.strokeWidth = u * 0.3f
                c.drawLine(cx - tw / 4, cy - th / 4, cx + tw / 4, cy + th / 4, p)
            }
            '~' -> { // reflexos
                p.color = 0x55FFFFFF
                val o = sin(relogio * 2f + x + y * 0.7f) * tw * 0.08f
                c.drawRect(cx - tw * 0.15f + o, cy - u * 0.3f, cx + tw * 0.05f + o, cy + u * 0.3f, p)
                // margem de terra se vizinho não é água
                if (Mapa.tile(x - 1, y) != '~' && Mapa.tile(x - 1, y) != 'D') borda(c, cx, cy, true)
                if (Mapa.tile(x, y - 1) != '~' && Mapa.tile(x, y - 1) != 'D') borda(c, cx, cy, false)
            }
            'D' -> {
                p.color = 0xFF8A5E2E.toInt(); p.strokeWidth = u * 0.35f
                for (k in -1..1) c.drawLine(cx - tw / 4 + k * tw / 6, cy - th / 4 - k * th / 6 + th / 12,
                    cx + tw / 4 + k * tw / 6, cy + th / 4 - k * th / 6 - th / 12, p)
            }
            '"' -> desenharTufos(c, cx, cy, false)
            '*' -> {
                val cores = intArrayOf(0xFFE53935.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFC107.toInt())
                for (k in 0 until 5) {
                    val ang = k * 1.3f + x
                    p.color = cores[(k + x + y) % 3]
                    c.drawCircle(cx + cos(ang) * tw * 0.22f, cy + sin(ang) * th * 0.22f, u * 0.9f, p)
                }
            }
            '.' -> if ((x * 7 + y * 13) % 5 == 0) {
                p.color = 0xFF4FA83C.toInt(); p.strokeWidth = u * 0.3f
                c.drawLine(cx - u, cy, cx - u * 0.6f, cy - u * 1.2f, p)
                c.drawLine(cx + u * 0.5f, cy + u * 0.4f, cx + u * 0.8f, cy - u * 0.8f, p)
            }
        }
    }

    private fun borda(c: Canvas, cx: Float, cy: Float, esquerda: Boolean) {
        p.color = 0xFF8B5A2B.toInt(); p.strokeWidth = u * 1.2f
        if (esquerda) c.drawLine(cx - tw / 2, cy, cx, cy - th / 2 + 0f, p.apply { })
        else c.drawLine(cx, cy - th / 2, cx + tw / 2, cy, p)
    }

    private fun desenharTufos(c: Canvas, cx: Float, cy: Float, frente: Boolean) {
        p.style = Paint.Style.FILL
        val n = if (frente) 3 else 4
        for (k in 0 until n) {
            val ox = (k - (n - 1) / 2f) * tw * 0.16f
            val oy = if (frente) th * 0.18f else (if (k % 2 == 0) -th * 0.1f else th * 0.1f)
            val bx = cx + ox; val by = cy + oy
            path.reset()
            path.moveTo(bx - tw * 0.08f, by)
            path.lineTo(bx - tw * 0.04f, by - th * 0.55f)
            path.lineTo(bx, by - th * 0.1f)
            path.lineTo(bx + tw * 0.04f, by - th * 0.6f)
            path.lineTo(bx + tw * 0.08f, by)
            path.close()
            p.color = if (k % 2 == 0) 0xFF2D7F2A.toInt() else 0xFF36912F.toInt()
            c.drawPath(path, p)
        }
    }

    private fun desenharObjeto(c: Canvas, x: Int, y: Int) {
        val cx = isoX(x.toFloat(), y.toFloat()); val cy = isoY(x.toFloat(), y.toFloat())
        if (cx < -tw * 2 || cx > width + tw * 2 || cy < -tw * 2 || cy > height + tw * 3) return
        when (val t = Mapa.tile(x, y)) {
            'T' -> desenharArvore(c, cx, cy, x, y)
            'C', 'c' -> bloco(c, cx, cy, x, y, 0xFFD94436.toInt(), 0xFFEDEDF2.toInt(), t == 'c', "CC".contains(Mapa.tile(x, y - 1)) || Mapa.tile(x, y - 1) == 'c')
            'M', 'm' -> bloco(c, cx, cy, x, y, 0xFF2F64D0.toInt(), 0xFFEDEDF2.toInt(), t == 'm', false)
            'H', 'h' -> bloco(c, cx, cy, x, y, 0xFF2952B8.toInt(), 0xFFE2CFA6.toInt(), t == 'h', false)
            'f' -> desenharCerca(c, cx, cy)
            'B' -> desenharPlaca(c, cx, cy)
        }
    }

    private fun mesmoPredio(a: Char, b: Char): Boolean = a.lowercaseChar() == b.lowercaseChar()

    /** Um bloco de prédio: une com vizinhos do mesmo tipo para formar um prédio. */
    private fun bloco(c: Canvas, cx: Float, cy: Float, x: Int, y: Int, telhado: Int, parede: Int, porta: Boolean, @Suppress("UNUSED_PARAMETER") x2: Boolean) {
        val t = Mapa.tile(x, y)
        val alt = th * 2.2f
        val top = cy - alt
        p.style = Paint.Style.FILL
        // parede frontal esquerda (lado +y) só se o vizinho de baixo não é do mesmo prédio
        if (!mesmoPredio(Mapa.tile(x, y + 1), t)) {
            path.reset()
            path.moveTo(cx - tw / 2, cy); path.lineTo(cx, cy + th / 2)
            path.lineTo(cx, top + th / 2); path.lineTo(cx - tw / 2, top); path.close()
            p.color = escurecer(parede, 0.92f); c.drawPath(path, p)
            // janela ou porta
            if (porta) {
                path.reset()
                path.moveTo(cx - tw * 0.36f, cy - th * 0.08f); path.lineTo(cx - tw * 0.14f, cy + th * 0.3f)
                path.lineTo(cx - tw * 0.14f, cy + th * 0.3f - alt * 0.55f); path.lineTo(cx - tw * 0.36f, cy - th * 0.08f - alt * 0.55f); path.close()
                p.color = 0xFF4FA3E0.toInt(); c.drawPath(path, p)
                p.color = 0xFF2B5F99.toInt(); p.strokeWidth = u * 0.3f
                c.drawLine(cx - tw * 0.25f, cy + th * 0.11f, cx - tw * 0.25f, cy + th * 0.11f - alt * 0.55f, p)
            } else {
                path.reset()
                path.moveTo(cx - tw * 0.36f, cy - alt * 0.45f); path.lineTo(cx - tw * 0.16f, cy - alt * 0.45f + th * 0.2f)
                path.lineTo(cx - tw * 0.16f, cy - alt * 0.75f + th * 0.2f); path.lineTo(cx - tw * 0.36f, cy - alt * 0.75f); path.close()
                p.color = 0xFF6BB8F0.toInt(); c.drawPath(path, p)
            }
            // faixa da cor do telhado (marquise)
            p.color = telhado; p.strokeWidth = u * 0.8f
            c.drawLine(cx - tw / 2, top + th * 0.25f, cx, top + th * 0.75f, p)
        }
        // parede frontal direita (lado +x)
        if (!mesmoPredio(Mapa.tile(x + 1, y), t)) {
            path.reset()
            path.moveTo(cx + tw / 2, cy); path.lineTo(cx, cy + th / 2)
            path.lineTo(cx, top + th / 2); path.lineTo(cx + tw / 2, top); path.close()
            p.color = escurecer(parede, 0.78f); c.drawPath(path, p)
            path.reset()
            path.moveTo(cx + tw * 0.16f, cy - alt * 0.45f + th * 0.2f); path.lineTo(cx + tw * 0.36f, cy - alt * 0.45f)
            path.lineTo(cx + tw * 0.36f, cy - alt * 0.75f); path.lineTo(cx + tw * 0.16f, cy - alt * 0.75f + th * 0.2f); path.close()
            p.color = 0xFF5AA6DC.toInt(); c.drawPath(path, p)
        }
        // telhado
        losango(cx, top, tw + 1, th + 1)
        p.color = if ((x + y) % 2 == 0) telhado else escurecer(telhado, 0.93f)
        c.drawPath(path, p)
        // símbolo no telhado (centro do prédio)
        if ((t == 'C' && x == 4 && y == 10) || (t == 'M' && x == 15 && y == 10)) {
            p.color = Color.WHITE; c.drawCircle(cx + tw / 4, top + th / 4, th * 0.45f, p)
            p.color = telhado; c.drawCircle(cx + tw / 4, top + th / 4, th * 0.28f, p)
            p.color = Color.WHITE; c.drawCircle(cx + tw / 4, top + th / 4, th * 0.12f, p)
            if (t == 'M') {
                texto.textSize = th * 0.5f; texto.color = Color.WHITE; texto.textAlign = Paint.Align.CENTER
            }
        }
    }

    private fun desenharArvore(c: Canvas, cx: Float, cy: Float, x: Int, y: Int) {
        p.style = Paint.Style.FILL
        p.color = 0x33000000
        c.drawOval(cx - tw * 0.32f, cy - th * 0.22f, cx + tw * 0.32f, cy + th * 0.22f, p)
        p.color = 0xFF6B4423.toInt()
        c.drawRect(cx - tw * 0.06f, cy - th * 0.9f, cx + tw * 0.06f, cy, p)
        val verde1 = if ((x + y) % 3 == 0) 0xFF2E8B3A.toInt() else 0xFF2A7F34.toInt()
        val verde2 = 0xFF3FAA48.toInt()
        for (k in 0 until 3) {
            val base = cy - th * (0.7f + k * 0.55f)
            val larg = tw * (0.42f - k * 0.1f)
            path.reset()
            path.moveTo(cx - larg, base); path.lineTo(cx, base - th * 1.1f); path.lineTo(cx + larg, base); path.close()
            p.color = verde1; c.drawPath(path, p)
            path.reset()
            path.moveTo(cx - larg * 0.7f, base - th * 0.1f); path.lineTo(cx - larg * 0.1f, base - th * 0.95f); path.lineTo(cx, base - th * 0.1f); path.close()
            p.color = verde2; c.drawPath(path, p)
        }
    }

    private fun desenharCerca(c: Canvas, cx: Float, cy: Float) {
        p.style = Paint.Style.FILL
        p.color = 0xFFF2F2F2.toInt()
        val h = th * 0.9f
        for (k in -1..1) {
            val bx = cx + k * tw * 0.18f; val by = cy - k * th * 0.18f
            c.drawRect(bx - u * 0.5f, by - h, bx + u * 0.5f, by, p)
        }
        p.strokeWidth = u * 0.6f
        c.drawLine(cx - tw * 0.25f, cy + th * 0.25f - h * 0.7f, cx + tw * 0.25f, cy - th * 0.25f - h * 0.7f, p)
        c.drawLine(cx - tw * 0.25f, cy + th * 0.25f - h * 0.3f, cx + tw * 0.25f, cy - th * 0.25f - h * 0.3f, p)
    }

    private fun desenharPlaca(c: Canvas, cx: Float, cy: Float) {
        p.style = Paint.Style.FILL
        p.color = 0xFF777788.toInt(); c.drawRect(cx - u * 0.4f, cy - th, cx + u * 0.4f, cy, p)
        p.color = 0xFFDDE3EE.toInt(); c.drawRect(cx - tw * 0.22f, cy - th * 1.9f, cx + tw * 0.22f, cy - th * 0.9f, p)
        p.color = 0xFF8899AA.toInt(); p.strokeWidth = u * 0.3f
        for (k in 1..3) c.drawLine(cx - tw * 0.16f, cy - th * (0.9f + k * 0.25f), cx + tw * 0.16f, cy - th * (0.9f + k * 0.25f), p)
    }

    private fun desenharPessoa(c: Canvas, cx: Float, cy: Float, cabelo: Int, roupa: Int, dir: Int, bob: Float, jogador: Boolean) {
        val s = tw / 10f
        p.style = Paint.Style.FILL
        p.color = 0x44000000
        c.drawOval(cx - s * 2.2f, cy - s * 0.8f, cx + s * 2.2f, cy + s * 0.8f, p)
        val by = cy - abs(bob) * s * 0.6f
        // pernas
        p.color = 0xFF2A3550.toInt()
        val passo = bob * s * 0.6f
        c.drawRect(cx - s * 1.1f, by - s * 3f, cx - s * 0.2f, by - s * 0.2f + passo, p)
        c.drawRect(cx + s * 0.2f, by - s * 3f, cx + s * 1.1f, by - s * 0.2f - passo, p)
        // corpo
        p.color = roupa
        c.drawRoundRect(cx - s * 1.6f, by - s * 6.2f, cx + s * 1.6f, by - s * 2.6f, s * 0.6f, s * 0.6f, p)
        if (jogador) { p.color = 0xFFF2C14E.toInt(); c.drawRect(cx + s * 0.9f, by - s * 6f, cx + s * 2f, by - s * 3.2f, p) } // mochila
        // cabeça
        p.color = 0xFFF5CBA7.toInt()
        c.drawCircle(cx, by - s * 8f, s * 2.1f, p)
        // cabelo
        p.color = cabelo
        c.drawArc(cx - s * 2.2f, by - s * 10.3f, cx + s * 2.2f, by - s * 6.6f, 180f, 180f, true, p)
        if (jogador) { // boné preto com aba roxa
            p.color = 0xFF1A1A1A.toInt()
            c.drawArc(cx - s * 2.3f, by - s * 10.8f, cx + s * 2.3f, by - s * 7f, 180f, 180f, true, p)
            p.color = 0xFF8E44FF.toInt()
            val abaX = when (dir) { 1 -> s * 1.2f; 3 -> -s * 1.2f; else -> 0f }
            c.drawRect(cx - s * 1.8f + abaX, by - s * 8.9f, cx + s * 1.8f + abaX, by - s * 8.2f, p)
        }
        // olhos (quando virado para a câmera)
        if (dir == 1 || dir == 2) {
            p.color = 0xFF222222.toInt()
            c.drawCircle(cx - s * 0.8f, by - s * 7.6f, s * 0.35f, p)
            c.drawCircle(cx + s * 0.8f, by - s * 7.6f, s * 0.35f, p)
        }
    }

    private fun desenharJogador(c: Canvas, cx: Float, cy: Float) {
        // sombra
        p.style = Paint.Style.FILL; p.color = 0x44000000
        c.drawOval(cx - tw * 0.22f, cy - th * 0.16f, cx + tw * 0.22f, cy + th * 0.16f, p)
        val linha = when (direcao) { 0 -> 0; 3 -> 3; else -> 1 }
        val espelhar = direcao == 1
        val coluna = if (progresso < 1f) 2 + passoAnim.toInt() % 4
                     else ((relogio * 1.6f).toInt() % 2)
        srcR.set(coluna * quadroW, linha * quadroH, (coluna + 1) * quadroW, (linha + 1) * quadroH)
        val h = tw * 1.15f
        val w = h * quadroW / quadroH
        dstR.set(cx - w / 2, cy - h + th * 0.12f, cx + w / 2, cy + th * 0.12f)
        if (espelhar) {
            c.save(); c.scale(-1f, 1f, cx, cy)
            c.drawBitmap(spriteJogador, srcR, dstR, pSprite)
            c.restore()
        } else c.drawBitmap(spriteJogador, srcR, dstR, pSprite)
    }

    private fun desenharSeguidor(c: Canvas, cx: Float, cy: Float) {
        val v = time.firstOrNull { it.hp > 0 } ?: time.first()
        p.style = Paint.Style.FILL; p.color = 0x44000000
        c.drawOval(cx - tw * 0.2f, cy - th * 0.14f, cx + tw * 0.2f, cy + th * 0.14f, p)
        val bmp = spritesValk[v.especie.id]
        val andando = progresso < 1f && (fpx != ftx || fpy != fty)
        if (bmp != null) {
            val coluna = if (andando) 2 + passoAnim.toInt() % 4 else ((relogio * 1.6f).toInt() % 2)
            desenharQuadro(c, bmp, fdir, coluna, false, cx, cy + th * 0.1f, tw * 0.8f)
        } else {
            val bob = if (andando) abs(sin(passoAnim * PI.toFloat())) * tw * 0.04f else 0f
            desenharCriatura(c, v.especie, cx, cy - tw * 0.18f - bob, tw * 0.17f, fdir == 0 || fdir == 3)
        }
    }

    /** Desenha um quadro de uma folha 6x4. pés em (cx, pesY), altura em px. */
    private fun desenharQuadro(c: Canvas, bmp: Bitmap, linha: Int, coluna: Int, espelhar: Boolean, cx: Float, pesY: Float, altura: Float) {
        val qw = bmp.width / 6; val qh = bmp.height / 4
        srcR.set(coluna * qw, linha * qh, (coluna + 1) * qw, (linha + 1) * qh)
        val w = altura * qw / qh
        dstR.set(cx - w / 2, pesY - altura, cx + w / 2, pesY)
        if (espelhar) { c.save(); c.scale(-1f, 1f, cx, pesY); c.drawBitmap(bmp, srcR, dstR, pSprite); c.restore() }
        else c.drawBitmap(bmp, srcR, dstR, pSprite)
    }

    /** Usa o sprite se existir; senão, o desenho por código. */
    private fun desenharValk(c: Canvas, e: Especie, cx: Float, cy: Float, r: Float, costas: Boolean) {
        val bmp = spritesValk[e.id]
        if (bmp == null) { desenharCriatura(c, e, cx, cy, r, costas); return }
        p.style = Paint.Style.FILL; p.color = 0x33000000
        c.drawOval(cx - r, cy + r * 0.75f, cx + r, cy + r * 1.05f, p)
        val coluna = (relogio * 1.6f + e.id).toInt() % 2
        desenharQuadro(c, bmp, if (costas) 0 else 2, coluna, false, cx, cy + r * 0.95f, r * 2.4f)
    }

    private fun desenharValkball(c: Canvas, cx: Float, cy: Float, r: Float) {
        p.style = Paint.Style.FILL
        p.color = 0xFF7B2FF7.toInt(); c.drawArc(cx - r, cy - r, cx + r, cy + r, 180f, 180f, true, p)
        p.color = 0xFFEEEEEE.toInt(); c.drawArc(cx - r, cy - r, cx + r, cy + r, 0f, 180f, true, p)
        p.color = 0xFF1B1B2F.toInt(); c.drawRect(cx - r, cy - r * 0.12f, cx + r, cy + r * 0.12f, p)
        c.drawCircle(cx, cy, r * 0.38f, p)
        p.color = Color.WHITE; c.drawCircle(cx, cy, r * 0.22f, p)
    }

    // =====================================================================
    // Desenho: UI
    // =====================================================================
    private fun caixa(c: Canvas, r: RectF) {
        p.style = Paint.Style.FILL
        p.color = 0xEE20242E.toInt(); c.drawRoundRect(r, u * 1.5f, u * 1.5f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = u * 0.6f
        p.color = 0xFFB8C4D8.toInt(); c.drawRoundRect(r, u * 1.5f, u * 1.5f, p)
        p.style = Paint.Style.FILL
    }

    private fun seta(c: Canvas, x: Float, y: Float) {
        path.reset(); path.moveTo(x, y - 2 * u); path.lineTo(x + 2.4f * u, y); path.lineTo(x, y + 2 * u); path.close()
        p.color = Color.WHITE; c.drawPath(path, p)
    }

    private fun desenharMenu(c: Canvas) {
        val r = RectF(width - 40 * u, 2 * u, width - 2 * u, 2 * u + opcoesMenu.size * 8 * u + 4 * u)
        caixa(c, r)
        texto.textSize = 5.5f * u; texto.color = Color.WHITE; texto.textAlign = Paint.Align.LEFT
        opcoesMenu.forEachIndexed { i, s ->
            val y = r.top + 8 * u + i * 8 * u
            c.drawText(s, r.left + 7 * u, y, texto)
            if (i == cursorMenu) seta(c, r.left + 3 * u, y - 1.8f * u)
        }
    }

    private fun desenharTime(c: Canvas) {
        val r = RectF(width * 0.15f, 5 * u, width * 0.85f, 75 * u)
        caixa(c, r)
        texto.textAlign = Paint.Align.LEFT
        time.forEachIndexed { i, v ->
            val y = r.top + 6 * u + i * 11 * u
            desenharValk(c, v.especie, r.left + 7 * u, y + 3 * u, 4f * u, false)
            texto.textSize = 4.6f * u; texto.color = Color.WHITE
            c.drawText("${v.nome}  Nv${v.nivel}  (${v.especie.tipo.nome})", r.left + 14 * u, y + 2 * u, texto)
            barraHp(c, r.left + 14 * u, y + 4.5f * u, 40 * u, v)
            texto.textSize = 3.8f * u
            c.drawText("${v.hp}/${v.hpMax}", r.left + 57 * u, y + 6.5f * u, texto)
        }
    }

    private fun desenharCaixaTexto(c: Canvas, s: String) {
        val r = RectF(width * 0.2f, height - 26 * u, width * 0.8f, height - 3 * u)
        caixa(c, r)
        texto.textSize = 5f * u; texto.color = Color.WHITE; texto.textAlign = Paint.Align.LEFT
        val linhas = quebrar(s, r.width() - 8 * u)
        linhas.forEachIndexed { i, l -> c.drawText(l, r.left + 4 * u, r.top + 8 * u + i * 6.5f * u, texto) }
        if ((relogio * 2).toInt() % 2 == 0) {
            path.reset(); val x = r.right - 5 * u; val y = r.bottom - 4 * u
            path.moveTo(x - 1.5f * u, y - 1.5f * u); path.lineTo(x + 1.5f * u, y - 1.5f * u); path.lineTo(x, y); path.close()
            p.color = Color.WHITE; c.drawPath(path, p)
        }
    }

    private fun quebrar(s: String, larg: Float): List<String> {
        val out = mutableListOf<String>(); var atual = ""
        for (palavra in s.split(" ")) {
            val teste = if (atual.isEmpty()) palavra else "$atual $palavra"
            if (texto.measureText(teste) > larg && atual.isNotEmpty()) { out.add(atual); atual = palavra } else atual = teste
        }
        if (atual.isNotEmpty()) out.add(atual)
        return out
    }

    private fun barraHp(c: Canvas, x: Float, y: Float, w: Float, v: Valkemon) {
        val f = v.hp / v.hpMax.toFloat()
        p.color = 0xFF444A55.toInt(); c.drawRoundRect(x, y, x + w, y + 2.2f * u, u, u, p)
        p.color = when { f > 0.5f -> 0xFF4CD964.toInt(); f > 0.2f -> 0xFFFFCC00.toInt(); else -> 0xFFFF3B30.toInt() }
        if (f > 0) c.drawRoundRect(x, y, x + w * f, y + 2.2f * u, u, u, p)
    }

    private fun desenharControles(c: Canvas) {
        dpadR = 14 * u
        dpadCx = 20 * u; dpadCy = height - 20 * u
        val alpha = 0x66
        p.style = Paint.Style.FILL
        p.color = Color.argb(alpha, 20, 20, 30)
        c.drawCircle(dpadCx, dpadCy, dpadR * 1.15f, p)
        // 4 setas diagonais
        val angulos = floatArrayOf(-45f, 45f, 135f, -135f)
        for (i in 0..3) {
            val a = Math.toRadians(angulos[i].toDouble())
            val ax = dpadCx + cos(a).toFloat() * dpadR * 0.65f
            val ay = dpadCy + sin(a).toFloat() * dpadR * 0.65f
            p.color = if (direcaoSegurada == i && dpadPointer >= 0) Color.argb(0xCC, 255, 255, 255) else Color.argb(0x88, 220, 220, 230)
            c.save(); c.rotate(angulos[i], ax, ay)
            path.reset(); path.moveTo(ax + dpadR * 0.3f, ay); path.lineTo(ax - dpadR * 0.15f, ay - dpadR * 0.28f)
            path.lineTo(ax - dpadR * 0.15f, ay + dpadR * 0.28f); path.close()
            c.drawPath(path, p); c.restore()
        }
        // A e B
        val rb = 7.5f * u
        rectA.set(width - 12 * u - rb, height - 26 * u - rb, width - 12 * u + rb, height - 26 * u + rb)
        rectB.set(width - 30 * u - rb, height - 14 * u - rb, width - 30 * u + rb, height - 14 * u + rb)
        p.color = if (aPressionado) 0xCC7B2FF7.toInt() else 0x887B2FF7.toInt()
        c.drawOval(rectA, p)
        p.color = if (bPressionado) 0xCC555566.toInt() else 0x88555566.toInt()
        c.drawOval(rectB, p)
        texto.textSize = 6f * u; texto.color = Color.WHITE; texto.textAlign = Paint.Align.CENTER
        c.drawText("A", rectA.centerX(), rectA.centerY() + 2.1f * u, texto)
        c.drawText("B", rectB.centerX(), rectB.centerY() + 2.1f * u, texto)
        // MENU
        if (tela == Tela.MUNDO || tela == Tela.MENU || tela == Tela.TIME) {
            rectStart.set(width - 22 * u, height - 48 * u, width - 4 * u, height - 41 * u)
            p.color = 0x88333344.toInt(); c.drawRoundRect(rectStart, 3 * u, 3 * u, p)
            texto.textSize = 3.8f * u
            c.drawText("MENU", rectStart.centerX(), rectStart.centerY() + 1.3f * u, texto)
        } else rectStart.setEmpty()
    }

    // =====================================================================
    // Título / escolha do inicial
    // =====================================================================
    private fun desenharTitulo(c: Canvas) {
        p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0xFF1B1035.toInt(), 0xFF3D1E7A.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        p.shader = null
        texto.textAlign = Paint.Align.CENTER
        texto.textSize = 11 * u; texto.color = 0xFFFFD34E.toInt()
        c.drawText("VALKEMON", width / 2f, 15 * u, texto)
        texto.textSize = 8 * u; texto.color = Color.WHITE
        c.drawText("BLACK", width / 2f, 24 * u, texto)
        texto.textSize = 4.2f * u; texto.color = 0xFFCCBBEE.toInt()
        c.drawText("Escolha seu primeiro Valkemon", width / 2f, 32 * u, texto)
        for (i in 0..2) {
            val e = Dex.especies[i]
            val cx = width * (i + 0.5f) / 3f
            val cy = 50 * u + if (i == cursorTitulo) sin(relogio * 6) * u else 0f
            if (i == cursorTitulo) {
                p.color = 0x33FFFFFF; c.drawCircle(cx, 52 * u, 15 * u, p)
            }
            desenharValk(c, e, cx, cy, 10 * u, false)
            texto.textSize = 5 * u; texto.color = Color.WHITE
            c.drawText(e.nome, cx, 71 * u, texto)
            texto.textSize = 3.8f * u; texto.color = e.tipo.cor
            c.drawText(e.tipo.nome, cx, 76 * u, texto)
        }
    }

    // =====================================================================
    // Batalha: desenho
    // =====================================================================
    private fun desenharBatalha(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.shader = LinearGradient(0f, 0f, 0f, h, 0xFFBFE6FF.toInt(), 0xFFE9F7D4.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p); p.shader = null
        val ele = inimigo ?: return
        val eu = time[ativo]
        val desliza = (1f - entradaBatalha) * w * 0.5f

        // plataformas
        p.color = 0xFF8FCB6A.toInt()
        c.drawOval(w * 0.58f + desliza, h * 0.36f, w * 0.88f + desliza, h * 0.48f, p)
        c.drawOval(w * 0.12f - desliza, h * 0.66f, w * 0.46f - desliza, h * 0.80f, p)

        // criaturas
        val ti = if (tremerInimigo > 0) sin(tremerInimigo * 60) * u * 1.5f else 0f
        val tj = if (tremerJogador > 0) sin(tremerJogador * 60) * u * 1.5f else 0f
        if (ele.hp > 0 || tremerInimigo > 0) desenharValk(c, ele.especie, w * 0.73f + desliza + ti, h * 0.33f, 11 * u, false)
        if (eu.hp > 0) desenharValk(c, eu.especie, w * 0.29f - desliza + tj, h * 0.62f, 14 * u, true)

        // caixas de HP
        infoHp(c, RectF(4 * u, 6 * u, 4 * u + 52 * u, 22 * u), ele, false)
        infoHp(c, RectF(w - 58 * u, h * 0.50f, w - 4 * u, h * 0.50f + 20 * u), eu, true)

        // menu de batalha
        if (dialogo.isEmpty() && faseBatalha != 2) {
            val r = RectF(w * 0.42f, h - 30 * u, w - 36 * u, h - 3 * u)
            caixa(c, r)
            val opcoes = if (faseBatalha == 0) listOf("LUTAR", "VALKBALL", "TIME", "FUGIR")
            else eu.especie.golpes.map { it.nome }
            texto.textSize = 4.6f * u; texto.color = Color.WHITE; texto.textAlign = Paint.Align.LEFT
            opcoes.forEachIndexed { i, s ->
                val ox = r.left + 7 * u + (i % 2) * r.width() / 2
                val oy = r.top + 10 * u + (i / 2) * 10 * u
                if (faseBatalha == 1) texto.color = eu.especie.golpes[i].tipo.cor else texto.color = Color.WHITE
                c.drawText(s, ox, oy, texto)
                if (i == cursorBatalha) seta(c, ox - 4 * u, oy - 1.6f * u)
            }
            if (faseBatalha == 0) {
                texto.color = 0xFFCCCCCC.toInt(); texto.textSize = 3.6f * u
                c.drawText("Valkballs: $valkballs", r.left + 3 * u, r.top - 1.5f * u, texto)
            }
        }
    }

    private fun infoHp(c: Canvas, r: RectF, v: Valkemon, mostrarNumeros: Boolean) {
        caixa(c, r)
        texto.textAlign = Paint.Align.LEFT; texto.textSize = 4.6f * u; texto.color = Color.WHITE
        c.drawText(v.nome, r.left + 3 * u, r.top + 6 * u, texto)
        texto.textAlign = Paint.Align.RIGHT
        c.drawText("Nv${v.nivel}", r.right - 3 * u, r.top + 6 * u, texto)
        texto.textSize = 3.2f * u; texto.textAlign = Paint.Align.LEFT; texto.color = 0xFFFFCC00.toInt()
        c.drawText("HP", r.left + 3 * u, r.top + 10.8f * u, texto)
        barraHp(c, r.left + 10 * u, r.top + 8.6f * u, r.width() - 14 * u, v)
        if (mostrarNumeros) {
            texto.color = Color.WHITE; texto.textAlign = Paint.Align.RIGHT; texto.textSize = 3.8f * u
            c.drawText("${v.hp}/${v.hpMax}", r.right - 3 * u, r.top + 16 * u, texto)
            // barra de XP
            p.color = 0xFF3A3F4A.toInt(); c.drawRect(r.left + 3 * u, r.bottom - 2.2f * u, r.right - 3 * u, r.bottom - 1.2f * u, p)
            p.color = 0xFF4FC3F7.toInt(); c.drawRect(r.left + 3 * u, r.bottom - 2.2f * u,
                r.left + 3 * u + (r.width() - 6 * u) * (v.xp / v.xpProx.toFloat()), r.bottom - 1.2f * u, p)
        }
    }

    /** Criaturas desenhadas por código (originais). */
    private fun desenharCriatura(c: Canvas, e: Especie, cx: Float, cy: Float, r: Float, costas: Boolean) {
        p.style = Paint.Style.FILL
        val resp = sin(relogio * 3f + e.id) * r * 0.04f
        p.color = 0x33000000
        c.drawOval(cx - r, cy + r * 0.75f, cx + r, cy + r * 1.05f, p)
        // corpo
        p.color = e.corCorpo
        c.drawOval(cx - r, cy - r * 0.8f + resp, cx + r, cy + r * 0.95f, p)
        // pés
        p.color = escurecer(e.corCorpo, 0.8f)
        c.drawOval(cx - r * 0.8f, cy + r * 0.6f, cx - r * 0.25f, cy + r, p)
        c.drawOval(cx + r * 0.25f, cy + r * 0.6f, cx + r * 0.8f, cy + r, p)
        // barriga
        p.color = e.corDetalhe
        if (!costas) c.drawOval(cx - r * 0.5f, cy - r * 0.05f, cx + r * 0.5f, cy + r * 0.75f, p)
        // traço da forma
        when (e.forma) {
            0 -> { // chama na cabeça
                val f = sin(relogio * 10f) * r * 0.08f
                path.reset(); path.moveTo(cx - r * 0.35f, cy - r * 0.7f + resp)
                path.quadTo(cx - r * 0.1f + f, cy - r * 1.7f, cx + r * 0.05f, cy - r * 1.3f)
                path.quadTo(cx + r * 0.3f - f, cy - r * 1.6f, cx + r * 0.35f, cy - r * 0.7f + resp); path.close()
                p.color = 0xFFFF9F1C.toInt(); c.drawPath(path, p)
                p.color = 0xFFFFE066.toInt(); c.drawCircle(cx, cy - r * 0.85f + resp, r * 0.18f, p)
            }
            1 -> { // orelhas
                p.color = e.corCorpo
                c.drawOval(cx - r * 0.9f, cy - r * 1.3f + resp, cx - r * 0.35f, cy - r * 0.4f, p)
                c.drawOval(cx + r * 0.35f, cy - r * 1.3f + resp, cx + r * 0.9f, cy - r * 0.4f, p)
                p.color = e.corDetalhe
                c.drawOval(cx - r * 0.78f, cy - r * 1.15f + resp, cx - r * 0.47f, cy - r * 0.55f, p)
                c.drawOval(cx + r * 0.47f, cy - r * 1.15f + resp, cx + r * 0.78f, cy - r * 0.55f, p)
            }
            2 -> { // folha
                path.reset(); path.moveTo(cx, cy - r * 0.75f + resp)
                path.quadTo(cx + r * 0.9f, cy - r * 1.5f, cx + r * 0.2f, cy - r * 1.75f)
                path.quadTo(cx - r * 0.1f, cy - r * 1.2f, cx, cy - r * 0.75f + resp); path.close()
                p.color = e.corDetalhe; c.drawPath(path, p)
            }
            3 -> { // asas / barbatanas
                p.color = escurecer(e.corCorpo, 0.85f)
                val a = sin(relogio * 8f) * r * 0.15f
                c.drawOval(cx - r * 1.5f, cy - r * 0.3f - a, cx - r * 0.7f, cy + r * 0.3f, p)
                c.drawOval(cx + r * 0.7f, cy - r * 0.3f - a, cx + r * 1.5f, cy + r * 0.3f, p)
            }
        }
        if (!costas) {
            // olhos
            p.color = Color.WHITE
            c.drawCircle(cx - r * 0.35f, cy - r * 0.3f + resp, r * 0.2f, p)
            c.drawCircle(cx + r * 0.35f, cy - r * 0.3f + resp, r * 0.2f, p)
            p.color = 0xFF1A1A1A.toInt()
            c.drawCircle(cx - r * 0.32f, cy - r * 0.28f + resp, r * 0.11f, p)
            c.drawCircle(cx + r * 0.38f, cy - r * 0.28f + resp, r * 0.11f, p)
            p.color = Color.WHITE
            c.drawCircle(cx - r * 0.29f, cy - r * 0.33f + resp, r * 0.04f, p)
            c.drawCircle(cx + r * 0.41f, cy - r * 0.33f + resp, r * 0.04f, p)
            // boca
            p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.06f; p.color = 0xFF1A1A1A.toInt()
            c.drawArc(cx - r * 0.15f, cy - r * 0.2f + resp, cx + r * 0.15f, cy + resp, 20f, 140f, false, p)
            p.style = Paint.Style.FILL
        }
    }

    private fun escurecer(cor: Int, f: Float): Int =
        Color.argb(Color.alpha(cor), (Color.red(cor) * f).toInt(), (Color.green(cor) * f).toInt(), (Color.blue(cor) * f).toInt())

    // =====================================================================
    // Save
    // =====================================================================
    fun salvar(silencioso: Boolean) {
        if (time.isEmpty()) return
        prefs.edit()
            .putInt("x", px).putInt("y", py)
            .putInt("balls", valkballs).putInt("dinheiro", dinheiro)
            .putString("time", time.joinToString(";") { it.salvar() })
            .putString("vistos", vistos.joinToString(","))
            .apply()
        if (!silencioso) falar("O jogo foi salvo!")
    }

    private fun carregar() {
        val t = prefs.getString("time", null) ?: return
        val lista = t.split(";").mapNotNull { Valkemon.carregar(it) }
        if (lista.isEmpty()) return
        time.addAll(lista)
        px = prefs.getInt("x", 11); py = prefs.getInt("y", 12); tx = px; ty = py; reposicionarSeguidor()
        valkballs = prefs.getInt("balls", 5); dinheiro = prefs.getInt("dinheiro", 3000)
        prefs.getString("vistos", "")!!.split(",").mapNotNull { it.toIntOrNull() }.forEach { vistos.add(it) }
        tela = Tela.MUNDO
        falar("Bem-vindo de volta a Valkemon Black!")
    }
}
