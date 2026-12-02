import csv,json,re,unittest
from pathlib import Path
from xml.etree import ElementTree
ROOT=Path(__file__).resolve().parents[1]
class RefrainTest(unittest.TestCase):
 def test_forty_five_exact_ordered_nodes_and_real_neighbours(self):
  path=ROOT/'docs/correspondances/frises-refrains.json'
  self.assertTrue(path.exists(),'45 transitions must be documented before runtime activation')
  d=json.loads(path.read_text());g=json.loads((ROOT/'app/src/main/assets/reader109/geometry.json').read_text())
  catalogue={x['id']:x for x in json.loads((ROOT/'docs/correspondances/catalogue-62.json').read_text())['dossiers']}
  atlas=list(csv.DictReader((ROOT/'hifz-app/src/main/assets/mawdudi_public/passages_v1.csv').read_text().splitlines()))
  refs=sorted(g['verses'],key=lambda r:tuple(map(int,r.split(':'))));texts=dict(zip(refs,(ROOT/'scripts/data/quran-uthmani-tanzil.txt').read_text().splitlines()))
  for id,count in [('R047',4),('R048',31),('R059',10)]:
   nodes=d['relations'][id]['nodes'];self.assertEqual(count,len(nodes));self.assertEqual(catalogue[id]['reperes'],[n['reference'] for n in nodes])
   for i,n in enumerate(nodes):
    s,a=map(int,n['reference'].split(':'));self.assertEqual(i+1,n['rank']);self.assertEqual(g['verses'][n['reference']][0],n['page'])
    for key,delta in [('before',-1),('after',1)]:
     x=n[key];self.assertEqual(f'{s}:{a+delta}',x['reference']);self.assertEqual(texts[x['reference']],x['arabic']);self.assertIn(x['page'],g['verses'][x['reference']])
    self.assertTrue(any(r['id']==n['atlasPassage'] and int(r['start'])<=a<=int(r['end']) for r in atlas))
  self.assertEqual('54:41',d['relations']['R047']['nodes'][-1]['after']['reference'])
  self.assertIn('Pharaon',d['relations']['R047']['nodes'][-1]['after']['theme'])
  self.assertEqual('55:78',d['relations']['R048']['nodes'][-1]['after']['reference'])
  self.assertEqual('77:50',d['relations']['R059']['nodes'][-1]['after']['reference'])
 def test_atlas_style_rail_has_six_visible_rahman_points_and_four_qamar_points(self):
  p=ROOT/'hifz-app/src/main/java/com/quransafeguard/hifz/preview/RefrainTimeline.java'
  s=p.read_text()
  comparison=(ROOT/'hifz-app/src/main/java/com/quransafeguard/hifz/preview/CorrespondenceComparisonActivity.java').read_text()
  self.assertIn('HorizontalScrollView',s)
  self.assertIn('Math.min(6, nodes.size())',s)
  self.assertIn('scroll.setHorizontalScrollBarEnabled(false)',s)
  self.assertIn('scroll.post(redraw[0])',s)
  self.assertIn('RefrainTimeline.append(this,root,relation.id,origin.toString(),timelineState,this::selectRefrain)',comparison)
  self.assertIn('private void selectRefrain(String ref)',comparison)
  self.assertIn('if(partnerOffset!=i){partnerOffset=i;changePartner(0);}',comparison)
  self.assertNotIn('RefrainTimeline.append(this,column',comparison)
  self.assertNotIn('Repères pédagogiques éditoriaux',s)
  self.assertIn('StudyReaderActivity.EXTRA_JUMP_VERSE',s)
  self.assertNotIn('HifzPrefs',s)
  self.assertNotIn('recordRepetition',s)
  builder=(ROOT/'scripts/build_correspondence_refrains.py').read_text()
  self.assertIn('VISUAL_CUES=',builder)
  for forbidden in ['RefrainAtlasThemes.load','MawdudiMapData.load','AyahThemesCueIndex.load',
                    'Atlas · Unit (editorial)','atlas.displayUnitTitle']:
   self.assertNotIn(forbidden,s+comparison)
  self.assertIn('class Marks extends View',s)
  self.assertIn('c.drawLine(',s)
  self.assertIn('c.drawCircle(',s)
  self.assertIn('scroll.post(redraw[0])',s)
  self.assertIn('n[15]',s)
  self.assertIn('n[16]',s)
  self.assertIn('n[14]',s)
  self.assertIn('Quran-context refrain station',s)
  self.assertIn('R.string.atlas_correspond_commentaries',comparison)
  self.assertIn('qortobi/sura77-aya50.html',comparison)
  document=json.loads((ROOT/'docs/correspondances/frises-refrains.json').read_text())
  self.assertEqual(2,document['version'])
  observed=[]
  for relation,expected in [('R047',4),('R048',31),('R059',10)]:
   items=document['relations'][relation]['nodes']
   self.assertEqual(expected,len(items))
   for n in items:
    self.assertTrue(n['stage_en'])
    for side in ('before','after'):
     cue=n[side]['cue_en']
     self.assertTrue(cue)
     self.assertLessEqual(len(cue.split()),2)
     self.assertEqual(n[side]['reference'].split(':')[0],n['reference'].split(':')[0])
    observed.append(n['before']['cue_en'])
  self.assertEqual(45,len(observed))
  self.assertNotIn('RAHMAN_EXCERPTS',s)
  self.assertNotIn('MURSALAT_EXCERPTS',s)
 def test_locale_resources_cover_every_station_without_english_fallback(self):
  document=json.loads((ROOT/'docs/correspondances/frises-refrains.json').read_text())
  expected=set()
  for relation,data in document['relations'].items():
   last=None
   for node in data['nodes']:
    for side in ('before','after'):
     expected.add('refrain_cue_'+node[side]['reference'].replace(':','_'))
    if node['stage_en']!=last:
     expected.add(f"refrain_phase_{relation.lower()}_{node['rank']}")
     last=node['stage_en']
  resources={}
  for locale in ('', '-en', '-wo'):
   path=ROOT/f'hifz-app/src/main/res/values{locale}/refrain_strings.xml'
   strings=ElementTree.parse(path).getroot()
   self.assertEqual(len(expected),len(strings))
   rows={entry.attrib['name']:entry.text for entry in strings}
   self.assertEqual(expected,rows.keys())
   self.assertTrue(all(value and value.strip() for value in rows.values()))
   resources[locale]=rows
  for key in expected:
   self.assertNotEqual(resources['-wo'][key],resources['-en'][key],key)
  screens=ROOT/'hifz-app/src/main/java/com/quransafeguard/hifz/preview'
  rail=(screens/'RefrainTimeline.java').read_text()
  dialog=(screens/'CorrespondenceComparisonActivity.java').read_text()
  self.assertIn('String beforeCue = cue(a, n[8])',rail)
  self.assertIn('detail.setText(phase(a, n)',rail)
  self.assertIn('RefrainTimeline.phase(this,currentRefrain)',dialog)
  self.assertNotRegex(dialog,r'currentRefrain\[1[456]\]')
 def test_every_admitted_correspondence_has_a_brief_in_each_language(self):
  res=ROOT/'hifz-app/src/main/res'
  texts={}
  for locale in ('', '-en', '-wo'):
   directory=res/f'values{locale}'
   titles=ElementTree.parse(directory/'atlas_relation_titles.xml').getroot()
   expected={entry.attrib['name'].replace('atlas_title_', 'atlas_brief_') for entry in titles}
   briefs=ElementTree.parse(directory/'atlas_relation_briefs.xml').getroot()
   self.assertEqual(61,len(expected))
   self.assertEqual(len(expected),len(briefs))
   rows={entry.attrib['name']:entry.text for entry in briefs}
   self.assertEqual(expected,rows.keys())
   self.assertTrue(all(value and value.strip() for value in rows.values()))
   texts[locale]=rows
  for key in texts['']:
   self.assertNotEqual(texts[''][key],texts['-en'][key],key)
   self.assertNotEqual(texts[''][key],texts['-wo'][key],key)
   self.assertNotEqual(texts['-en'][key],texts['-wo'][key],key)
if __name__=='__main__':unittest.main()
