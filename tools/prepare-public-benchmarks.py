"""Fetch only pinned public sources into the task-owned ignored cache. Never rewrites dirty checkouts."""
import json
import hashlib
from pathlib import Path, PurePosixPath
import subprocess

ROOT=Path(__file__).resolve().parents[1]
CACHE=ROOT/'.benchmark-cache'
SOURCES=json.loads((ROOT/'benchmarks/public/sources.json').read_text(encoding='utf-8'))['sources']
reviews=[(path.parent,json.loads(path.read_text(encoding='utf-8')))
         for path in sorted((ROOT/'benchmarks/real-changes').rglob('source.json'))]
for _, metadata in reviews:
    if 'name' in metadata:
        SOURCES.append(dict(name=metadata['name'], repository=metadata['repository']+'.git',
                            commit=metadata['head'], sourceRoot='.'))
for entry in SOURCES:
    target=CACHE/entry['name']
    if not target.exists():
        target.mkdir(parents=True)
        subprocess.run(['git','init',str(target)],check=True)
        subprocess.run(['git','-C',str(target),'remote','add','origin',entry['repository']],check=True)
    actual_remote=subprocess.check_output(['git','-C',str(target),'remote','get-url','origin'],text=True).strip()
    if actual_remote!=entry['repository']: raise RuntimeError(f'Unexpected remote for {target.name}')
    if subprocess.check_output(['git','-C',str(target),'status','--porcelain'],text=True).strip():
        raise RuntimeError(f'Cache checkout has local changes: {target}')
    present=subprocess.run(['git','-C',str(target),'cat-file','-e',entry['commit']+'^{commit}'],capture_output=True).returncode==0
    if not present: subprocess.run(['git','-C',str(target),'fetch','--depth','1','origin',entry['commit']],check=True)
    subprocess.run(['git','-C',str(target),'checkout','--detach',entry['commit']],check=True)
    # Fresh git archive avoids metadata, generated files and line-ending differences in checkout settings.
    archive=target.with_suffix('.zip')
    tree=entry['commit'] if entry['sourceRoot']=='.' else entry['commit']+':'+entry['sourceRoot']
    subprocess.run(['git','-C',str(target),'archive','--format=zip','--output='+str(archive),tree],check=True)
    print(entry['name'],entry['commit'],flush=True)

# Replay the exact upstream patch behind the real-change review, not a hypothetical edit.
for review, metadata in reviews:
    entry=next(s for s in SOURCES if s['commit']==metadata['head'] and s['repository'].removesuffix('.git')==metadata['repository'])
    target=CACHE/entry['name']
    base=metadata['base']
    present=subprocess.run(['git','-C',str(target),'cat-file','-e',base+'^{commit}'],capture_output=True).returncode==0
    if not present: subprocess.run(['git','-C',str(target),'fetch','--depth','1','origin',base],check=True)
    header=subprocess.check_output(['git','-C',str(target),'cat-file','-p',metadata['head']]).split(b'\n\n',1)[0]
    if ('parent '+base).encode('ascii') not in header.splitlines():
        raise RuntimeError('Review base is not a parent of the pinned change commit')
    paths=metadata['files']
    if not paths or any(PurePosixPath(p).is_absolute() or '..' in PurePosixPath(p).parts or '\\' in p for p in paths):
        raise ValueError('Invalid upstream review paths')
    changed=subprocess.check_output(['git','-C',str(target),'diff','--no-ext-diff','--no-textconv','--name-only',base,metadata['head']]).decode('utf-8').splitlines()
    if sorted(changed)!=sorted(paths):
        raise RuntimeError('Reviewed patch file list is not the whole pinned commit change')
    patch=subprocess.check_output(['git','-C',str(target),'diff','--no-ext-diff','--no-textconv','--no-color','--unified=3','--src-prefix=a/','--dst-prefix=b/',base,metadata['head'],'--',*paths])
    expected=(review/metadata.get('patch','pagination.patch')).read_bytes()
    if patch!=expected or hashlib.sha256(patch).hexdigest()!=metadata['patchSha256']:
        raise RuntimeError('Reviewed upstream patch differs from pinned before/after source')
    print('Real change patch verified:',base,'->',metadata['head'],flush=True)
