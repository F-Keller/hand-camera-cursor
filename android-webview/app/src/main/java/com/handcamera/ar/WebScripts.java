package com.handcamera.ar;

import org.json.JSONObject;

/** JavaScript used to find the focused text field of a page and type into it. */
final class WebScripts {
    private WebScripts() {}

    /** Focused element, looking inside shadow roots and frames of the same site. */
    private static final String FOCUSED =
        "var a=document.activeElement;"
            + "for(var i=0;i<12&&a;i++){"
            + "if(a.shadowRoot&&a.shadowRoot.activeElement){a=a.shadowRoot.activeElement;continue;}"
            + "if(a.tagName==='IFRAME'){var d=null;try{d=a.contentDocument;}catch(e){}"
            + "if(d&&d.activeElement){a=d.activeElement;continue;}}"
            + "break;}"
            + "var typed=a&&a.tagName==='INPUT'&&/^(text|search|email|url|tel|password|number)?$/i.test(a.getAttribute('type')||'');"
            + "var ok=!!a&&!a.disabled&&!a.readOnly&&(typed||a.tagName==='TEXTAREA'||a.isContentEditable);";

    /**
     * Rich editors such as WhatsApp's lose the new letter when it follows a deletion at once, but
     * accept it typed over the selected old one.
     */
    private static final String REMOVE_LAST =
        "if(a.isContentEditable)d.getSelection().modify('extend','backward','character');"
            + "else d.execCommand('delete');";

    static final String PROBE =
        "(function(){" + FOCUSED
            + "var t=ok?(a.isContentEditable?a.innerText:a.value)||'':'';"
            + "return {focused:ok,text:t.slice(-240),password:!!typed&&a.type==='password'};})()";

    /** Returns false when there is no field within reach. */
    static final String BACKSPACE =
        "(function(){" + FOCUSED + "if(!ok)return false;a.ownerDocument.execCommand('delete');return true;})()";

    static final String BLUR = "(function(){" + FOCUSED + "if(ok)a.blur();})()";

    static final String PAUSE_MEDIA =
        "(function(){document.querySelectorAll('video,audio').forEach(function(m){m.pause();});})()";

    /**
     * Lists and date fields normally open an Android dialog. A page inside a virtual display cannot
     * show one, and trying to closes the app, so lists open inside the page and dates are typed.
     */
    static final String PICKERS =
        "(function(){if(window.__hcPickers)return;window.__hcPickers=true;"
            + "function box(css,text){var e=document.createElement('div');e.style.cssText=css;"
            + "if(text)e.textContent=text;return e;}"
            + "function open(list){"
            + "var back=box('position:fixed;inset:0;z-index:2147483647;background:rgba(0,0,0,.6);display:flex;"
            + "align-items:center;justify-content:center');"
            + "var panel=box('box-sizing:border-box;width:86%;max-height:88%;overflow:auto;border-radius:14px;"
            + "background:#fff;color:#111;font:18px sans-serif');"
            + "Array.prototype.forEach.call(list.options,function(o,i){"
            + "if(o.hidden)return;"
            + "var row=box('padding:14px 18px;border-bottom:1px solid #ddd;background:'+(o.selected?'#cfe9e4':'#fff')"
            + "+(o.disabled?';opacity:.4':''),o.label||o.text||' ');"
            + "row.addEventListener('click',function(e){e.stopPropagation();if(o.disabled)return;"
            + "if(list.multiple)o.selected=!o.selected;else list.selectedIndex=i;"
            + "back.remove();"
            + "list.dispatchEvent(new Event('input',{bubbles:true}));"
            + "list.dispatchEvent(new Event('change',{bubbles:true}));});"
            + "panel.appendChild(row);});"
            + "back.appendChild(panel);back.addEventListener('click',function(e){e.stopPropagation();back.remove();});"
            + "(document.fullscreenElement||document.body).appendChild(back);}"
            + "var hints={date:'aaaa-mm-dd',time:'hh:mm',month:'aaaa-mm',week:'aaaa-W00',"
            + "'datetime-local':'aaaa-mm-ddThh:mm',color:'#rrggbb'};"
            + "function target(e){return e.composedPath?e.composedPath()[0]:e.target;}"
            + "window.addEventListener('mousedown',function(e){var t=target(e);"
            + "if(t&&/^(OPTION|OPTGROUP)$/.test(t.tagName))t=t.closest('select');"
            + "if(!t||t.tagName!=='SELECT'||t.disabled)return;"
            + "e.preventDefault();e.stopPropagation();setTimeout(function(){open(t);},0);},true);"
            + "window.addEventListener('click',function(e){var t=target(e);"
            + "if(!t||t.tagName!=='INPUT'||!hints[t.type]||t.disabled||t.readOnly)return;"
            + "e.preventDefault();var hint=hints[t.type],value=t.value;"
            + "t.type='text';t.placeholder=hint;t.value=value;t.focus();},true);"
            + "})()";

    /**
     * Makes the video fill the window on YouTube. In a wide window its phone page keeps the top bar
     * and shrinks the video to two thirds; if the page ever changes, that is what comes back.
     */
    static String fillWithVideo(boolean watching) {
        return "(function(){"
            + "if(!document.getElementById('hcFill')){var s=document.createElement('style');s.id='hcFill';"
            + "s.textContent='html.hcFill ytm-mobile-topbar-renderer{display:none!important}"
            + "html.hcFill #player-container-id{position:fixed!important;top:0!important;left:0!important;"
            + "width:100vw!important;height:100vh!important;z-index:1000!important}"
            + "html.hcFill #player,html.hcFill #movie_player{width:100vw!important;height:100vh!important}';"
            + "(document.head||document.documentElement).appendChild(s);}"
            + "var c=document.documentElement.classList,had=c.contains('hcFill');c.toggle('hcFill'," + watching + ");"
            + "if(had!==" + watching + ")setTimeout(function(){window.dispatchEvent(new Event('resize'));},60);"
            + "})()";
    }

    /**
     * Types the way a real keyboard does, so pages built with React and similar notice it. Returns
     * false when there is no field to type into.
     */
    static String insert(String text, boolean replaceLast) {
        String quoted = JSONObject.quote(text);
        return "(function(){" + FOCUSED
            + "if(!ok)return false;"
            + "var d=a.ownerDocument;"
            + (replaceLast ? REMOVE_LAST : "")
            + "if(d.execCommand('insertText',false," + quoted + "))return true;"
            + "if(a.isContentEditable)return false;"
            + "var p=a.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
            + "Object.getOwnPropertyDescriptor(p,'value').set.call(a,a.value+" + quoted + ");"
            + "a.dispatchEvent(new Event('input',{bubbles:true}));"
            + "return true;})()";
    }
}
