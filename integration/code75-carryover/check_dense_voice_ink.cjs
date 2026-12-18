const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const root = 'hifz-app/src/main/';
const reader = fs.readFileSync(root+'assets/hifzreader/reader.js','utf8');
const voice = fs.readFileSync(root+'java/com/quransafeguard/hifz/preview/VoiceQuickReview.java','utf8');
const first = reader.indexOf('function voiceAyahSignBoxes(');
assert.ok(first >= 0,'QCF verse signs need their own protected artwork boxes');
const end = reader.indexOf('\nfunction ',first+10);
const ctx = {};
vm.runInNewContext(reader.slice(first,end)+'\nthis.boxes=voiceAyahSignBoxes;',ctx);
const ident={inverse(){return {multiply:m=>m}}};
const visible={getBBox:()=>({x:10,y:20,width:5,height:8}),getScreenCTM:()=>({x:4,y:-2})};
const hidden={getBBox:()=>({x:10,y:20,width:0,height:8}),getScreenCTM:visible.getScreenCTM};
const svg={
 getScreenCTM:()=>ident,
 querySelectorAll(sel){assert.equal(sel,'#ayah_markers > g');return [visible,hidden];},
 createSVGPoint(){return {x:0,y:0,matrixTransform(m){return {x:this.x+m.x,y:this.y+m.y}}};},
};
assert.deepEqual(JSON.parse(JSON.stringify(ctx.boxes(svg,1,1))),[[13,17,20,27]]);
assert.ok(voice.includes('ink.push(...verseSigns)'));
assert.ok(voice.includes("if(denseDoubts&&!selected)fallbackBar(style,true)"));
assert.ok(voice.includes("if(consonant)glyph('consonant','diamond',false)"));
assert.ok(voice.includes("if(vowel)glyph('vowel','triangle',consonant)"));
assert.ok(voice.includes("rectMinus([b],neighbors.concat(verseSigns))"));
console.log('Original verse ornaments protected; dense doubts use only a discreet cue.');
