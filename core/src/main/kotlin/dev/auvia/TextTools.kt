package dev.auvia

import kotlin.math.sqrt

data class Passage(val position: Int, val text: String)
private val sentenceBreak = Regex("""(?<=[.!?。！？])\s+|[\r\n]+""")
private val words = Regex("""[\p{L}\p{N}]+""")
private val noise = setOf("the","and","for","this","that","with","from","are","was","have","has","not","you","but","your")

fun highlights(input: String, query: String = "", limit: Int = 3): List<Passage> {
    require(input.length <= 12000 && limit in 1..10)
    val passages = input.split(sentenceBreak).map { it.trim() }.filter { it.isNotBlank() }
        .mapIndexed { i, s -> Passage(i + 1, s) }.distinctBy { it.text.lowercase() }
    fun terms(text: String) = words.findAll(text.lowercase()).map { it.value }
        .filter { it.length >= 3 && it !in noise }.toSet()
    val keywords = terms(query)
    val tokens = passages.associateWith { terms(it.text) }
    val counts = tokens.values.flatten().groupingBy { it }.eachCount()
    val candidates = if (query.isBlank()) passages else passages.filter { it.text.contains(query.trim(), true) ||
        tokens.getValue(it).any(keywords::contains) }
    return candidates.sortedByDescending { item ->
        val terms = tokens.getValue(item)
        terms.sumOf { counts.getValue(it) + if (it in keywords) 12001 else 0 }.toDouble() /
            sqrt(terms.size.coerceAtLeast(1).toDouble())
    }.take(limit).sortedBy { it.position }
}
