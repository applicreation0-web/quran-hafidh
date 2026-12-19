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
assert.ok(voice.includes("data-voice-mark':'highlight'"),'The word has one plain highlight, not a diagnosis glyph');
assert.ok(voice.includes('rectMinus([b],neighbors.concat(verseSigns))'));
assert.ok(!voice.includes('denseDoubts'),'Do not pile uncertainty cues on printed words');
assert.ok(voice.includes("var alpha=atlasFinal?'.29'"),'Finished correction must use one opacity for every reported word');
assert.ok(voice.includes('if(atlasFinal||confirmed.length||selected)'), 'Unselected uncertain words use the same final wash');
assert.ok(voice.includes('setAtlasFolded(!atlasFolded)'), 'Fold without closing and discarding selection');
assert.ok(voice.includes("atlasVerifyTab"),'The correction tray needs a separate optional word tab');
assert.ok(voice.includes("markers(pageView,painted,atlasWordReview()?atlasPaintRows():rows"),'Filter only the correction render');
assert.ok(voice.includes("atlasFoldButton=Ui.iconButton"),'The fold affordance is an icon, not a word');
console.log('Original verse ornaments protected; correction uses one plain word highlight.');
