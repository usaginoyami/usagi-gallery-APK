package com.usaginoyami.gallery

/** Grupo de arquivos idênticos (mesmo conteúdo). [keep] é o que sobra se você apagar os outros. */
data class DupGroup(val items: List<Media>, val keep: Media) {
    /** Espaço liberado se só [keep] ficar. */
    val reclaimable: Long get() = items.filter { it.id != keep.id }.sumOf { it.size }
}

/** Lógica pura da tela Limpeza (duplicadas e maiores arquivos). Testada na JVM. */
object CleanupLogic {

    /** Mesmo tipo, tamanho, dimensões e duração: só esses podem ser iguais, então só esses vão para o hash. */
    private data class Key(val video: Boolean, val size: Long, val w: Int, val h: Int, val dur: Long)

    fun candidateGroups(items: List<Media>): List<List<Media>> =
        items.filter { it.size > 0 }
            .groupBy { Key(it.isVideo, it.size, it.width, it.height, it.durationMs) }
            .values.filter { it.size >= 2 }

    /** Fica o mais antigo (data da foto); empate: o de menor id. */
    fun pickKeep(group: List<Media>): Media = group.minWith(compareBy<Media>({ it.takenMs }, { it.id }))

    /** [hashes] = id -> hash do conteúdo (só dos candidatos). Agrupa os que têm hash igual; ignora os sem hash. */
    fun groupsFromHashes(candidates: List<List<Media>>, hashes: Map<Long, String>): List<DupGroup> =
        candidates.flatMap { cand ->
            cand.filter { it.id in hashes }.groupBy { hashes.getValue(it.id) }.values
                .filter { it.size >= 2 }
                .map { DupGroup(it, pickKeep(it)) }
        }.sortedByDescending { it.reclaimable }

    /** Itens que a tela pré-seleciona: todos menos o [DupGroup.keep] de cada grupo. */
    fun defaultSelection(groups: List<DupGroup>): Set<Long> =
        groups.flatMap { g -> g.items.filter { it.id != g.keep.id }.map { it.id } }.toSet()

    /** Marcar [id] não pode selecionar o grupo inteiro: sempre sobra pelo menos um. */
    fun canSelect(groups: List<DupGroup>, selected: Set<Long>, id: Long): Boolean {
        val g = groups.firstOrNull { grp -> grp.items.any { it.id == id } } ?: return true
        return g.items.count { it.id !in selected && it.id != id } >= 1
    }

    enum class Kind { ALL, VIDEOS, PHOTOS }

    /** Maiores primeiro. */
    fun largest(items: List<Media>, kind: Kind): List<Media> =
        items.filter {
            when (kind) {
                Kind.ALL -> true
                Kind.VIDEOS -> it.isVideo
                Kind.PHOTOS -> !it.isVideo
            }
        }.sortedWith(compareByDescending<Media> { it.size }.thenBy { it.id })

    fun totalSize(items: Collection<Media>): Long = items.sumOf { it.size }
}
