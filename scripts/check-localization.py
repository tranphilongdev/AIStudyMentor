"""Check language coverage, format compatibility and text extracted from Android layouts."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'app/src/main/res'
ANDROID = '{http://schemas.android.com/apk/res/android}'
issues = []

def strings(folder):
    result = {}
    for file in sorted(folder.glob('*.xml')):
        for item in ET.parse(file).getroot().findall('string'):
            name = item.attrib['name']
            if name in result: issues.append(f'{folder.name}: duplicate {name}')
            result[name] = (item.text or '', item.attrib.get('translatable') != 'false')
    return result

def placeholders(value):
    return sorted(re.findall(r'%(\d+)\$[-+0-9.,]*(\w)', value.replace('%%', '')))

default = strings(RES / 'values')
vietnamese = strings(RES / 'values-vi')
for name, (value, translatable) in default.items():
    if not translatable: continue
    if name not in vietnamese:
        issues.append(f'Vietnamese translation missing: {name}')
    elif placeholders(value) != placeholders(vietnamese[name][0]):
        issues.append(f'Format arguments differ: {name}')
    if re.search(r'[À-ỹĐđ]', value):
        issues.append(f'Vietnamese text in English resources: {name}')
for name in vietnamese:
    if name not in default: issues.append(f'Unknown Vietnamese resource: {name}')
for file in (RES / 'layout').glob('*.xml'):
    for item in ET.parse(file).iter():
        for attribute in ('text', 'hint', 'contentDescription'):
            value = item.get(ANDROID + attribute, '')
            if value and not value.startswith(('@', '?')):
                issues.append(f'Hardcoded {attribute} in {file.name}: {value}')

if issues:
    raise SystemExit('\n'.join(issues))
print(f'PASS: {sum(t for _, t in default.values())} English/Vietnamese strings; matching format arguments; no hardcoded layout text.')
