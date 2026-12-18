package com.friday.tutor.cloud

import org.json.JSONArray
import org.json.JSONObject

/**
 * 3-way merge of JSON text: [base] = what both devices had at the last sync.
 * Lists are merged item by item (by "id", else "date"), so a note/memory/task added on the
 * phone and another added on the tablet are both kept, and deletions on one side are respected.
 */
object JsonMerge {
    private fun parse(s: String?): Any? = try {
        when {
            s == null -> null
            s.trimStart().startsWith("[") -> JSONArray(s)
            s.trimStart().startsWith("{") -> JSONObject(s)
            else -> s
        }
    } catch (e: Exception) { s }

    fun merge(base: String?, local: String, remote: String, localNewer: Boolean): String {
        if (local == remote) return local
        if (base == local) return remote
        if (base == remote) return local
        val m = merge3(parse(base), parse(local), parse(remote), localNewer)
        return m?.toString() ?: if (localNewer) local else remote
    }

    private fun same(a: Any?, b: Any?): Boolean = when {
        a == null || b == null -> a == null && b == null
        else -> a.toString() == b.toString()
    }

    private fun keyOf(x: Any?): String = when (x) {
        is JSONObject -> x.optString("id").ifBlank { x.opt("date")?.toString().orEmpty() }.ifBlank { x.toString() }
        else -> x.toString()
    }

    private fun merge3(b: Any?, l: Any?, r: Any?, localNewer: Boolean): Any? {
        if (same(l, r)) return l
        if (same(b, l)) return r
        if (same(b, r)) return l
        if (l is JSONArray && r is JSONArray) {
            val base = (b as? JSONArray)?.let { a -> (0 until a.length()).associate { keyOf(a.opt(it)) to a.opt(it) } } ?: emptyMap()
            val lm = LinkedHashMap<String, Any?>(); for (i in 0 until l.length()) lm[keyOf(l.opt(i))] = l.opt(i)
            val rm = LinkedHashMap<String, Any?>(); for (i in 0 until r.length()) rm[keyOf(r.opt(i))] = r.opt(i)
            val out = JSONArray()
            val keys = LinkedHashSet<String>().apply { addAll(lm.keys); addAll(rm.keys) }
            for (k in keys) {
                val inL = lm.containsKey(k); val inR = rm.containsKey(k); val bv = base[k]
                val v: Any? = when {
                    inL && inR -> merge3(bv, lm[k], rm[k], localNewer)
                    inL -> if (base.containsKey(k) && same(bv, lm[k])) null else lm[k]   // deleted on the other device
                    else -> if (base.containsKey(k) && same(bv, rm[k])) null else rm[k]
                }
                if (v != null) out.put(v)
            }
            return out
        }
        if (l is JSONObject && r is JSONObject) {
            val bo = b as? JSONObject
            val out = JSONObject()
            val keys = LinkedHashSet<String>().apply { l.keys().forEach { add(it) }; r.keys().forEach { add(it) } }
            for (k in keys) {
                val inL = l.has(k); val inR = r.has(k); val bv = bo?.opt(k)
                val v: Any? = when {
                    inL && inR -> merge3(bv, l.opt(k), r.opt(k), localNewer)
                    inL -> if (bo?.has(k) == true && same(bv, l.opt(k))) null else l.opt(k)
                    else -> if (bo?.has(k) == true && same(bv, r.opt(k))) null else r.opt(k)
                }
                if (v != null) out.put(k, v)
            }
            return out
        }
        return if (localNewer) l else r
    }
}
