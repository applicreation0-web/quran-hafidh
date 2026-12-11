package com.quransafeguard.hifz.preview;

import org.json.JSONArray;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** A thin, unfilled inspection outline on the canonical 345 x 550 folio.
 * The SVG glyphs, mask, reading order and page viewBox are never transformed.
 */
final class VoiceWordOutline {
    private VoiceWordOutline(){}
    static void show(MushafView view,int page,Word word,boolean uncertain){
        if(view==null)return;
        JSONArray boxes=new JSONArray();
        if(word!=null&&word.page==page)
            for(WordGeometryRepository.WordBox b:WordGeometryRepository.shared(view.getContext()).wordsForPage(page))
                if(b.surah==word.surah&&b.ayah==word.ayah&&b.word==word.index)boxes.put(b.boxJson());
        String js="(function(){"
            +"var old=document.getElementById('haafidh-voice-word-outline');if(old)old.remove();"
            +"var svg=document.querySelector('#mushaf svg'),rows="+boxes.toString()+";"
            +"if(!svg||rows.length!==1||!svg.viewBox)return;"
            +"var v=svg.viewBox.baseVal;if(v.x!==0||v.y!==0||v.width!==345||v.height!==550)return;"
            +"var b=rows[0],ns='http://www.w3.org/2000/svg',g=document.createElementNS(ns,'g');"
            +"g.setAttribute('id','haafidh-voice-word-outline');g.setAttribute('pointer-events','none');"
            +"var r=document.createElementNS(ns,'rect');"
            +"r.setAttribute('x',b[0]);r.setAttribute('y',b[1]);"
            +"r.setAttribute('width',b[2]-b[0]);r.setAttribute('height',b[3]-b[1]);"
            +"r.setAttribute('fill','"+(uncertain?"none":"#888888")+"');r.setAttribute('fill-opacity','0.20');r.setAttribute('stroke','#121211');"
            +"r.setAttribute('stroke-width','1.35');"
            +(uncertain?"r.setAttribute('stroke-dasharray','2 2');":"")
            +"g.appendChild(r);svg.appendChild(g);})();";
        view.evaluateJavascript(js,ignored->view.localCounterChanged());
    }
}
