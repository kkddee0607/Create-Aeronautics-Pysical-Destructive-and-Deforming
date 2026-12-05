#!/usr/bin/env python3
"""Static source/metadata inventory. Does not execute Gradle, Java tests, or the game."""
from pathlib import Path
import re,json,sys
r=Path(__file__).resolve().parents[1]
main=r/'src/main/java/com/physicaldestroydeform'
read=lambda p:p.read_text(encoding='utf-8')
core=read(main/'PhysicalDestroyDeform.java');gradle=read(r/'build.gradle')
mod=read(r/'src/main/resources/META-INF/neoforge.mods.toml')
bridge=read(main/'collision/MomentumRuntimeBridge.java');mix=read(main/'mixin/SableStepSnapshotMixin.java')
focused=re.findall(r"includeTestsMatching '([\w.]+)'",gradle)
ids=r/'docs/PDD-1.0.13-Integrated-Design-Specification.md'
checks={
 'metadata': 'version="0.6.2"' in mod and "version = '0.6.2'" in gradle and 'BUILD_VERSION = "0.6.2"' in core,
 'entrypoint': 'new MomentumRuntimeBridge()' in core and 'RealFixRuntimeBridge' not in core,
 'old runtime not in production': not (main/'collision/RealFixRuntimeBridge.java').exists(),
 'one original solver call': mix.count('original.call(pipeline,dt)')==1 and 'MomentumStepCapture.before(system,pipeline,dt)' in mix and 'MomentumStepCapture.after(system,pipeline,before)' in mix,
 'single source': 'MomentumImpactSolver.solve(' in bridge and 'MomentumContactMath.measuredForce(' in bridge and 'rawImpactScalar()' not in bridge,
 'actual commit wiring': all(s in bridge for s in ['ledger.issueContactSeeds(', 'worldCommit.offer(grant,materials,targets)', 'plotCommit.offer(grant,materials,targets)']),
 'mixin present': 'SableStepSnapshotMixin' in json.loads(read(r/'src/main/resources/pdd.mixins.json'))['mixins'],
 'focused test sources': bool(focused) and len(focused)==len(set(focused)) and all((r/'src/test/java'/Path(x.replace('.','/')+'.java')).is_file() for x in focused),
 'release README': read(r/'README.md').startswith('# PDD 0.6.2') and 'physical-destroy-deform-0.6.2.jar' in read(r/'README.md'),
}
# Deleted approval symbols must not survive in live code or test fixtures.
java_sources=list((r/'src').rglob('*.java'))
retired=[Path(x).stem for x in read(r/'scripts/retired-classes.txt').splitlines() if x.strip()]
checks['retired symbols absent']=not any(re.search(r'\b(?:'+ '|'.join(map(re.escape,retired))+r')\b',read(p)) for p in java_sources)
checks['retired runtime properties absent']=not any(re.search(r'pdd\.(?:rootfix3|stabilizer|pleasefix|realfix|proxy)\.',read(p)) for p in java_sources)
checks['geometry recovery wired']='MomentumContactRecovery.recover(' in bridge
checks['root boundary active']='withRootBoundary(true)' in read(main/'stress/StressRuntime.java') and 'distributeRootRegions()' in read(main/'stress/StressPropagation.java')
checks['stress journal v7']='VERSION=7;' in read(main/'stress/StressReservationJournal.java') and 'version>=7' in read(main/'stress/StressReservationJournal.java')
checks['current IDS']=ids.is_file() and read(ids).startswith('# PDD 통합 설계서 1.0.13\n') and ids.relative_to(r).as_posix() in read(r/'README.md')
retired_tests={Path(x).name for x in read(r/'scripts/retired-test-suites.txt').splitlines() if x.strip()}
checks['retired test suites absent']=not any(p.name in retired_tests for p in (r/'src/test/java').rglob('*.java'))
for k,v in checks.items():print(('PASS' if v else 'FAIL'),k)
files=list((r/'src/test/java').rglob('*.java'))
print('JUnit @Test declarations (inventory, not executed):',sum(len(re.findall(r'@Test\b',read(p))) for p in files),'files:',len(files))
if not all(checks.values()):sys.exit(1)
