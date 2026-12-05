package com.quransafeguard.hifz.preview;

import org.json.JSONArray;

/**
 * Verse-anchored, two-lane contextual affordances on the OUTSIDE of the QCF
 * folio: link-2 for Similitudes, approved link for Correspondances.
 * Reads actual .ayahPolygon coordinates, never inserts inside the SVG.
 * Shared legacy disposal hook ensures masking removes both kinds immediately.
 */
final class CorrespondenceGutterMarkers {
    private CorrespondenceGutterMarkers() {}

    static void show(MushafView view, JSONArray similitudes, JSONArray correspondances) {
        if(view==null)return;
        JSONArray links=similitudes==null?new JSONArray():similitudes;
        JSONArray parallels=correspondances==null?new JSONArray():correspondances;
        JSONArray labels = new JSONArray()
            .put(view.getContext().getString(R.string.atlas_marker_similarity))
            .put(view.getContext().getString(R.string.correspondence_title))
            .put(view.getContext().getString(R.string.atlas_marker_folio))
            .put(view.getContext().getString(R.string.ui_close));
        String js="(function(){"+
          "if(window.__haafidhAtlasMarkerDispose){window.__haafidhAtlasMarkerDispose();window.__haafidhAtlasMarkerDispose=null;}"+
          "var old=document.getElementById('atlas-discriminant-marks');if(old)old.remove();"+
          "var host=document.getElementById('box'),m=document.getElementById('mushaf');if(!host||!m)return;"+
          "var links="+links.toString()+",parallels="+parallels.toString()+";"+
          "var labels="+labels.toString()+";"+
          "var items=[],seen={};"+
          "function append(rows,kind){rows.forEach(function(ref){if(!/^\\d+:\\d+$/.test(ref))return;"+
          "var key=kind+ref;if(seen[key])return;seen[key]=1;items.push({ref:ref,kind:kind});});}"+
          "append(links,'similarity');append(parallels,'correspondence');"+
          "var hasLeft=items.some(function(item){return item.kind==='similarity';});"+
          "var hasRight=items.some(function(item){return item.kind==='correspondence';});"+
          "var touch,gap,lane;function fit(){"+
          "var w=host.clientWidth,h=host.clientHeight;"+
          "touch=w>=480?48:44;gap=2;lane=touch+gap;"+
          // Preserve the canonical reader's 36px gutters. A one-sided marker lane
          // must not squeeze the opposite page badge off-screen. Only move the
          // folio from centre if the natural height-limited gutters are insufficient.
          "if(!items.length){m.style.marginLeft=m.style.marginRight=m.style.width='';return;}"+
          "var minLeft=hasLeft?Math.max(36,lane+gap):36;"+
          "var minRight=hasRight?Math.max(36,lane+gap):36;"+
          "var width=Math.max(0,Math.min(w-minLeft-minRight,(h-4)*345/550));"+
          "var free=w-width,left=Math.max(minLeft,Math.min(free-minRight,free/2)),right=free-left;"+
          "m.style.marginLeft=Math.max(0,left-right)+'px';"+
          "m.style.marginRight=Math.max(0,right-left)+'px';"+
          "m.style.width=width+'px';}"+
          "fit();window.dispatchEvent(new Event('resize'));if(!items.length)return;"+
          "var root=document.createElement('div');root.id='atlas-discriminant-marks';"+
          "root.style.cssText='position:absolute;inset:0;z-index:9;pointer-events:none';host.appendChild(root);"+
          "var linkIcon='<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"26\" height=\"26\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\">"+
          "<path d=\"M9 17H7A5 5 0 0 1 7 7h2\"/><path d=\"M15 7h2a5 5 0 1 1 0 10h-2\"/><line x1=\"8\" x2=\"16\" y1=\"12\" y2=\"12\"/></svg>';"+
          "var correspondenceIcon='<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"26\" height=\"26\">"+
          "<path fill=\"currentColor\" fill-rule=\"evenodd\" transform=\"translate(2.000000 22.000000) scale(0.11627907 -0.11627907)\""+
          " d=\"M99 170 c-14 -4 -20 -8 -32 -20 -7 -7 -8 -10 -6 -15 1 -2 7 -4 10 -3 1 0 6 3 10 7 9 8 16 12 24 14 16 3 33 -4 42 -16 4 -7 8 -18 7 -25 0 -12 -6 -24 -15 -33 -8 -8 -10 -12 -6 -17 2 -2 4 -2 7 -2 4 0 5 0 11 7 15 15 21 27 21 46 0 10 -2 16 -6 25 -5 10 -9 15 -16 20 -15 12 -34 16 -51 12z M100 112 c-5 -5 -18 -18 -29 -29 -17 -18 -20 -21 -20 -24 0 -4 4 -9 8 -9 4 0 6 2 37 33 28 29 29 29 23 34 -2 2 -4 3 -6 3 -4 0 -5 -1 -13 -8z M28 111 c-4 -2 -19 -20 -21 -25 -10 -20 -9 -43 3 -61 4 -6 13 -15 19 -18 9 -5 18 -7 30 -7 19 0 29 4 43 18 9 9 11 12 10 16 -1 4 -4 6 -8 6 -3 0 -5 -1 -10 -6 -11 -11 -13 -12 -26 -16 -8 -2 -19 -1 -30 5 -4 2 -15 13 -15 15 0 1 -1 2 -2 4 -2 3 -2 4 -2 16 l0 14 3 6 c3 3 7 9 10 12 7 7 8 10 8 14 0 2 -2 6 -3 7 -2 1 -7 1 -9 0z\"/></svg>';"+
          "function open(item){var p=item.ref.split(':');"+
          "if(item.kind==='similarity')HifzNative.comparisonTap(Number(p[0]),Number(p[1]));"+
          "else HifzNative.correspondenceTap(Number(p[0]),Number(p[1]));}"+
          "function label(item){return (item.kind==='similarity'?labels[0]:labels[1])+' '+item.ref;}"+
          "var groups={},dialog=null;"+
          "function closeGroup(){dialog.close();HifzNative.setMarkerDialogOpen(false);}"+
          "function showGroup(side){if(dialog)dialog.remove();"+
          "dialog=document.createElement('dialog');dialog.setAttribute('aria-label',labels[2]);"+
          "dialog.style.cssText='pointer-events:auto;max-height:75vh;overflow:auto;background:#faf8f2;color:#121211';"+
          "dialog.addEventListener('cancel',function(e){e.preventDefault();closeGroup();});"+
          "var close=document.createElement('button');close.type='button';close.textContent=labels[3];"+
          "close.style.minHeight='44px';close.addEventListener('click',function(e){e.stopPropagation();closeGroup();});dialog.appendChild(close);"+
          "groups[side].rows.forEach(function(item){var entry=document.createElement('button');entry.type='button';"+
          "entry.textContent=label(item);entry.setAttribute('data-verse',item.ref);"+
          "entry.style.cssText='display:block;width:100%;min-height:44px';"+
          "entry.addEventListener('click',function(e){e.stopPropagation();closeGroup();open(item);});"+
          "dialog.appendChild(entry);});root.appendChild(dialog);dialog.showModal();HifzNative.setMarkerDialogOpen(true);}"+
          "['left','right'].forEach(function(side){var button=document.createElement('button');button.type='button';"+
          "button.style.cssText='position:absolute;box-sizing:border-box;width:var(--tap);height:var(--tap);visibility:hidden;pointer-events:auto;"+
          "border:1px solid #777;border-radius:6px;background:#faf8f2;color:#121211';"+
          "button.setAttribute('aria-haspopup','dialog');"+
          "button.addEventListener('click',function(e){e.stopPropagation();showGroup(side);});"+
          "groups[side]={button:button,rows:[]};root.appendChild(button);});"+
          "items.forEach(function(item){var btn=document.createElement('button');"+
          "btn.type='button';btn.style.cssText='position:absolute;box-sizing:border-box;width:var(--tap);height:var(--tap);margin:0;padding:0;"+
          "border:none;background:transparent;color:#121211;pointer-events:auto;"+
          "display:flex;align-items:center;justify-content:center';"+
          "btn.setAttribute('aria-label',label(item));"+
          "btn.setAttribute('title',btn.getAttribute('aria-label'));"+
          "btn.innerHTML=item.kind==='similarity'?linkIcon:correspondenceIcon;"+
          "btn.firstElementChild.style.cssText='box-sizing:content-box;width:var(--glyph);height:var(--glyph);padding:2px;border:1px solid #777;border-radius:4px;background:#faf8f2';"+
          "btn.addEventListener('click',function(e){e.stopPropagation();open(item);});"+
          "item.button=btn;root.appendChild(btn);});"+
          "var disposed=false,pending=false;function layout(){pending=false;if(disposed)return;fit();"+
          "var f=host.getBoundingClientRect(),q=m.getBoundingClientRect();"+
          "root.style.setProperty('--tap',touch+'px');root.style.setProperty('--glyph',Math.min(26,Math.max(14,q.width*0.05))+'px');"+
          "var l=q.left-f.left,r=f.right-q.right;"+
          "var polys=m.querySelectorAll('.ayahPolygon'),placed={left:[],right:[]};"+
          // Reserve actual visible page and Hizb badge rectangles, not a guessed
          // vertical interval. The decorative threads may run behind a marker,
          // but neither labelled canonical badge may be obscured.
          "var badges=['pagebadge','rubmark'].map(function(id){return document.getElementById(id);})"+
          ".filter(function(el){return el&&el.classList.contains('show');})"+
          ".map(function(el){var b=el.getBoundingClientRect();return {left:b.left-f.left,right:b.right-f.left,top:b.top-f.top,bottom:b.bottom-f.top};});"+
          "function clearBadges(x,y){return badges.every(function(b){return x+touch+1<=b.left||x>=b.right+1||y+touch+1<=b.top||y>=b.bottom+1;});}"+
          "var overflow={left:[],right:[]},visible={left:[],right:[]};"+
          "var positioned=[];items.forEach(function(item){var p=item.ref.split(':'),anchor=null;"+
          "for(var i=0;i<polys.length;i++){var poly=polys[i];"+
          "if(poly.getAttribute('data-verse')===item.ref||"+
          "(poly.getAttribute('surah')===p[0]&&poly.getAttribute('ayah')===p[1])){"+
          "var rect=poly.getBoundingClientRect();if(!anchor||rect.top<anchor.top)anchor=rect;}}"+
          "if(anchor)positioned.push({item:item,y:anchor.top-f.top});"+
          "else item.button.style.visibility='hidden';});"+
          "positioned.sort(function(a,b){return a.y-b.y;});"+
          "positioned.forEach(function(row){var item=row.item,side=item.kind==='similarity'?'left':'right';"+
          "if(side==='left'&&l+0.5<lane){side=r+0.5>=lane?'right':null;}"+
          "if(side==='right'&&r+0.5<lane){side=l+0.5>=lane?'left':null;}"+
          "if(!side){item.button.style.visibility='hidden';return;}"+
          "var x=side==='left'?l-lane:q.right-f.left+gap;"+
          "var maxY=Math.max(0,host.clientHeight-touch),desired=Math.max(0,Math.min(maxY,row.y-touch/2));"+
          "var used=placed[side],pos=null;"+
          // Nearest available tap target; never overlap icons or Quran ink.
          "for(var d=0;d<=maxY+2;d+=2){var up=desired-d,down=desired+d;"+
          "if(up>=0&&clearBadges(Math.round(x),Math.round(up))&&used.every(function(y){return Math.abs(y-up)>=touch;})){pos=up;break;}"+
          "if(d>0&&down<=maxY&&clearBadges(Math.round(x),Math.round(down))&&used.every(function(y){return Math.abs(y-down)>=touch;})){pos=down;break;}}"+
          "if(pos===null){item.button.style.visibility='hidden';overflow[side].push(item);return;}"+
          "used.push(pos);visible[side].push(item);"+
          "item.button.style.visibility='visible';item.button.style.left=Math.round(x)+'px';"+
          "item.button.style.top=Math.round(pos)+'px';});"+
          "['left','right'].forEach(function(side){var group=groups[side],rows=overflow[side];"+
          "group.button.style.visibility='hidden';if(!rows.length)return;"+
          "var anchor=visible[side].pop();if(!anchor)return;"+
          "anchor.button.style.visibility='hidden';rows.unshift(anchor);group.rows=rows;"+
          "group.button.style.left=anchor.button.style.left;group.button.style.top=anchor.button.style.top;"+
          "group.button.textContent='+'+rows.length;group.button.setAttribute('aria-label',labels[2]+' · '+rows.length);"+
          "group.button.style.visibility='visible';});}"+
          "function schedule(){if(pending)return;pending=true;requestAnimationFrame(layout);}"+
          "var observer=typeof ResizeObserver==='function'?new ResizeObserver(schedule):null;"+
          "if(observer){observer.observe(host);observer.observe(m);}"+
          "window.addEventListener('resize',schedule,{passive:true});"+
          "window.__haafidhAtlasMarkerDispose=function(){disposed=true;if(observer)observer.disconnect();m.style.marginLeft=m.style.marginRight=m.style.width='';"+
          "window.removeEventListener('resize',schedule);if(dialog){dialog.remove();HifzNative.setMarkerDialogOpen(false);}};"+
          "schedule();requestAnimationFrame(schedule);"+
          "})();";
        view.evaluateJavascript(js,null);
    }
}