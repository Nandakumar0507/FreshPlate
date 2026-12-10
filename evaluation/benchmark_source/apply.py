from pathlib import Path
import hashlib, shutil, sys
root=Path(sys.argv[1]); here=Path(__file__).resolve().parent
p=root/'app/src/main/java/com/example/executorchllamademo/ui/viewmodel/ChatViewModel.kt'
assert hashlib.sha256(p.read_bytes()).hexdigest() in ('3923997205ec41aded8d9abf1a23f357659b0bdacb63fadce0948420243cb5b1',hashlib.sha256((here/'ChatViewModel.kt').read_bytes()).hexdigest()), 'Source changed; stop and review'
backup=p.with_suffix('.kt.freshplate-final-backup')
if not backup.exists(): shutil.copy2(p,backup)
shutil.copy2(here/'ChatViewModel.kt',p)
d=root/'app/src/debug'; dest=d/'java/com/example/executorchllamademo'; dest.mkdir(parents=True,exist_ok=True)
m=d/'AndroidManifest.xml'
assert not m.exists() or m.read_text()==(here/'AndroidManifest.xml').read_text(), 'Existing debug manifest; merge manually'
shutil.copy2(here/'AndroidManifest.xml',m); shutil.copy2(here/'FreshPlateBenchmarkActivity.kt',dest)
shutil.copytree(here/'android_test_images',d/'assets/freshplate/android_test_images',dirs_exist_ok=True)
print('Patched chat and debug benchmark')
