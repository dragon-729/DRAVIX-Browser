package com.dravix.browser.adblock

/** Builds the JavaScript that hides elements. Selectors come from filter lists, so they are embedded only as escaped string literals. */
object CosmeticScript {
    fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when {
                c == '\\' -> sb.append("\\\\")
                c == '"' -> sb.append("\\\"")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' || c == '\u2028' || c == '\u2029' || c == '<' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    /**
     * Each selector is validated on a detached fragment first, because one invalid selector would otherwise
     * invalidate the whole CSS rule. The style element is reused, so running the script twice is harmless.
     */
    fun build(selectors: List<String>): String {
        val arr = selectors.joinToString(",", "[", "]") { quote(it) }
        return """(function(){try{var l=$arr;var f=document.createDocumentFragment();var ok=[];
for(var i=0;i<l.length;i++){try{f.querySelector(l[i]);ok.push(l[i]);}catch(e){}}
var s=document.getElementById('dravix-cosmetic');
if(!s){s=document.createElement('style');s.id='dravix-cosmetic';(document.head||document.documentElement).appendChild(s);}
s.textContent=ok.length?ok.join(',')+'{display:none!important}':'';
}catch(e){}})();"""
    }
}
