from pathlib import Path
import shutil, subprocess, os, zipfile, yaml, re
root=Path(__file__).resolve().parents[1]
src=root/'backend'
from tempfile import TemporaryDirectory
build = TemporaryDirectory(prefix='threadhub-')
stage = Path(build.name)
shutil.copy2(src/'pom.xml',stage/'pom.xml')
shutil.copytree(src/'src/main/java',stage/'src/main/java',dirs_exist_ok=True)
res=Path('src/main/resources')
shutil.copytree(src/res/'mapper',stage/res/'mapper',dirs_exist_ok=True)
shutil.copytree(src/res/'search',stage/res/'search',dirs_exist_ok=True)
config=yaml.safe_load((src/res/'application.yml').read_text(encoding='utf8'))
spring=config['spring']
spring['datasource'].pop('password',None)
spring['data']['redis']={'host':'redis','port':6379}
spring['ai']['deepseek'].pop('api-key',None)
spring['ai']['deepseek']['chat']['options']['model']='deepseek-flash'
spring['ai']['openai']['api-key']='embedding-disabled'
spring['ai']['openai']['base-url']='http://127.0.0.1:1'
spring['ai']['vectorstore']['elasticsearch']['initialize-schema']=False
spring['kafka']['bootstrap-servers']='kafka:9092'
config['canal'].update(username='',password='',filter=r'threadhub_auth\.outbox')
config['oss']={'folder':'avatars','endpoint':'oss-cn-beijing.aliyuncs.com'}
config['logging']['level']['[com.threadhub]']='INFO'
(stage/res/'application.yml').write_text(yaml.safe_dump(config,sort_keys=False,allow_unicode=True),encoding='utf8')
os.environ['MAVEN_OPTS']='-Xmx256m -XX:ActiveProcessorCount=2'
subprocess.run(['mvn.cmd' if os.name == 'nt' else 'mvn', *(['-o'] if os.getenv('MAVEN_OFFLINE') else []), '-B', '-DskipTests', 'package'],cwd=stage,check=True)
jar=stage/'target/threadhub-1.0-SNAPSHOT.jar'
with zipfile.ZipFile(jar) as z:
 assert not any(n.endswith('.pem') for n in z.namelist())
 y=z.read('BOOT-INF/classes/application.yml')
 for k in (root/'.local/docker-secrets').iterdir():
  if k.is_file() and k.stat().st_size>12: assert k.read_bytes() not in y
shutil.copy2(jar,root/'docker/api/app.jar')
