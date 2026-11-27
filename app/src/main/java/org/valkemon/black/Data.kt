package org.valkemon.black

import kotlin.math.max
import kotlin.random.Random

enum class Tipo(val nome: String, val cor: Int) {
    FOGO("Fogo", 0xFFE8572A.toInt()),
    AGUA("Água", 0xFF2A8BE8.toInt()),
    PLANTA("Planta", 0xFF3FB34F.toInt()),
    NORMAL("Normal", 0xFFB8A88A.toInt());

    fun multiplicador(alvo: Tipo): Float = when {
        this == FOGO && alvo == PLANTA -> 2f
        this == AGUA && alvo == FOGO -> 2f
        this == PLANTA && alvo == AGUA -> 2f
        this == FOGO && alvo == AGUA -> 0.5f
        this == AGUA && alvo == PLANTA -> 0.5f
        this == PLANTA && alvo == FOGO -> 0.5f
        else -> 1f
    }
}

data class Golpe(val nome: String, val tipo: Tipo, val poder: Int)

data class Especie(
    val id: Int, val nome: String, val tipo: Tipo,
    val hpBase: Int, val ataqueBase: Int, val defesaBase: Int,
    val corCorpo: Int, val corDetalhe: Int, val forma: Int,
    val golpes: List<Golpe>
)

object Dex {
    private val investida = Golpe("Investida", Tipo.NORMAL, 35)
    val especies = listOf(
        Especie(0, "Ignivar", Tipo.FOGO, 39, 52, 43, 0xFFF0703A.toInt(), 0xFFFFD34E.toInt(), 0,
            listOf(investida, Golpe("Brasa", Tipo.FOGO, 45))),
        Especie(1, "Aquari", Tipo.AGUA, 44, 48, 55, 0xFF4AA8F0.toInt(), 0xFFFFFFFF.toInt(), 1,
            listOf(investida, Golpe("Jato d'Água", Tipo.AGUA, 45))),
        Especie(2, "Folhix", Tipo.PLANTA, 45, 49, 49, 0xFF5CC46A.toInt(), 0xFF2E7D32.toInt(), 2,
            listOf(investida, Golpe("Folha Cortante", Tipo.PLANTA, 45))),
        Especie(3, "Pombix", Tipo.NORMAL, 40, 45, 40, 0xFFC9A97A.toInt(), 0xFFF5E6C8.toInt(), 3,
            listOf(investida, Golpe("Bicada", Tipo.NORMAL, 40))),
        Especie(4, "Roedin", Tipo.NORMAL, 30, 56, 35, 0xFF9B7BC4.toInt(), 0xFFEDE0FF.toInt(), 1,
            listOf(investida, Golpe("Mordida", Tipo.NORMAL, 45))),
        Especie(5, "Larvo", Tipo.PLANTA, 45, 30, 35, 0xFFA6D94A.toInt(), 0xFFFFE066.toInt(), 2,
            listOf(investida, Golpe("Semente", Tipo.PLANTA, 35))),
        Especie(6, "Peixor", Tipo.AGUA, 35, 40, 50, 0xFFF29E4C.toInt(), 0xFF4AA8F0.toInt(), 3,
            listOf(investida, Golpe("Bolhas", Tipo.AGUA, 35))),
        Especie(7, "Brasito", Tipo.FOGO, 38, 41, 40, 0xFFD63A3A.toInt(), 0xFFFF9F43.toInt(), 0,
            listOf(investida, Golpe("Faísca", Tipo.FOGO, 35)))
    )
    val selvagensRota = listOf(3, 4, 5, 6, 7)
}

class Valkemon(val especie: Especie, var nivel: Int) {
    var xp = 0
    var hp = hpMax

    val hpMax get() = (especie.hpBase * 2 * nivel) / 100 + nivel + 10
    val ataque get() = (especie.ataqueBase * 2 * nivel) / 100 + 5
    val defesa get() = (especie.defesaBase * 2 * nivel) / 100 + 5
    val xpProx get() = nivel * nivel * 5
    val nome get() = especie.nome

    fun danoContra(alvo: Valkemon, golpe: Golpe): Pair<Int, Float> {
        val mult = golpe.tipo.multiplicador(alvo.especie.tipo) *
                (if (golpe.tipo == especie.tipo) 1.5f else 1f)
        val base = ((2 * nivel / 5 + 2) * golpe.poder * ataque / max(1, alvo.defesa)) / 50 + 2
        val dano = max(1, (base * mult * Random.nextDouble(0.85, 1.0)).toInt())
        return dano to golpe.tipo.multiplicador(alvo.especie.tipo)
    }

    /** Retorna true se subiu de nível. */
    fun ganharXp(qtd: Int): Boolean {
        xp += qtd
        var subiu = false
        while (xp >= xpProx) {
            xp -= xpProx
            val antes = hpMax
            nivel++
            hp += hpMax - antes
            subiu = true
        }
        return subiu
    }

    fun salvar() = "${especie.id},$nivel,$xp,$hp"

    companion object {
        fun carregar(s: String): Valkemon? = try {
            val p = s.split(",")
            Valkemon(Dex.especies[p[0].toInt()], p[1].toInt()).apply { xp = p[2].toInt(); hp = p[3].toInt() }
        } catch (e: Exception) { null }
    }
}

/**
 * Mapa em grade isométrica. Legenda:
 *  .  grama        ,  caminho de pedra   ~  água        T  árvore
 *  "  mato alto    f  cerca              D  píer        *  flores
 *  C  centro (telhado vermelho)  c  porta do centro (cura)
 *  M  loja (telhado azul)        m  porta da loja
 *  H  casa                       h  porta da casa
 *  B  placa
 */
object Mapa {
    val linhas = listOf(
        "TTTTTTTTTTTTTTTTTTTTTT",
        "T\"\"\"\"\"\"..T.\"\"\"\"\"\"\"\"\"\"T",
        "T\"\"\"\"\"\"...\"\"\"\"\"\"\"\"\"\"\"T",
        "T\"\"\"..\"\"..\"\"\"\"T\"\"\"\"\"\"T",
        "T\"\"\"..\"\"\"..\"\"\"\"\"\"..\"\"T",
        "TT\"\"\"\"\"\"\"..\"\"\"\"\"\"..TTT",
        "TTT\"\"\"\"T\"..\"\"\"\"\"\"\"\"TTT",
        "TTTTTTTTT..TTTTTTTTTTT",
        "T*..f.....,,.....f..*T",
        "T..CCCC...,,..MMMM...T",
        "T..CCCC...,,..MMMM...T",
        "T..CCcC...,,..MmMM...T",
        "TB.,,,,,,,,,,,,,,,,..T",
        "T.....,,,,,,,,,,.....T",
        "T.HHH.,..***..,f~~~~~T",
        "T.HHH.,..*T*..,f~~~~~T",
        "T.HhH.,..***..,D~~~~~T",
        "T..,,,,.......,DD~~~~T",
        "T*...........,.*~~~~~T",
        "TTTTTTTTTTTTTTTTTTTTTT"
    )
    val largura = linhas[0].length
    val altura = linhas.size

    fun tile(x: Int, y: Int): Char =
        if (y !in 0 until altura || x !in 0 until largura) 'T' else linhas[y][x]

    fun bloqueado(x: Int, y: Int): Boolean = tile(x, y) in "TfCMH~B"
}

data class Npc(val x: Int, val y: Int, val corCabelo: Int, val corRoupa: Int, val falas: List<String>)

val npcs = listOf(
    Npc(6, 13, 0xFF5A3A1E.toInt(), 0xFF3A5FCD.toInt(),
        listOf("Bem-vindo à Cidade Aurora!", "Dizem que no mato ao norte vivem muitos Valkemons.")),
    Npc(17, 12, 0xFF7A2E1E.toInt(), 0xFFE57AB0.toInt(),
        listOf("Se seu Valkemon cansar, entre no Centro Valk.", "Lá eles curam tudo de graça!")),
    Npc(2, 11, 0xFF8A5A2E.toInt(), 0xFFFFFFFF.toInt(),
        listOf("Sou a enfermeira do Centro Valk.", "Entre pela porta para curar seu time."))
)
