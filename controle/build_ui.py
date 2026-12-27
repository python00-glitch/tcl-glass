"""Junta a interface em um arquivo só, com os desenhos (shaders) e a letra da pasta da TV."""
import base64, json, os, sys
here = os.path.dirname(os.path.abspath(__file__))
tv = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, '..', 'tv', 'assets')
font = 'data:font/ttf;base64,' + base64.b64encode(open(os.path.join(tv, 'Funnel.ttf'), 'rb').read()).decode()
sh = {f: open(os.path.join(here, 'shaders', f), encoding='utf8').read() for f in ('bg.frag', 'dot.frag', 'glass.frag')}
h = open(os.path.join(here, 'src', 'ui.html'), encoding='utf8').read().replace('@@SH', json.dumps(sh)).replace('@@FONT', font)
os.makedirs(os.path.join(here, 'assets'), exist_ok=True)
open(os.path.join(here, 'assets', 'index.html'), 'w', encoding='utf8').write(h)
