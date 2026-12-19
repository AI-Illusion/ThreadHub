#!/bin/bash
set -eu
cd /home/admin/canal-server
umask 077
mkdir -p logs/canal
sed -i 's/^canal.auto.scan = true/canal.auto.scan = false/;s/^canal.instance.parser.parallel = true/canal.instance.parser.parallel = false/;s/^canal.instance.memory.buffer.size = .*/canal.instance.memory.buffer.size = 4096/' conf/canal.properties
cat >conf/example/instance.properties <<EOF
canal.instance.mysql.slaveId=202
canal.instance.gtidon=false
canal.instance.master.address=mysql:3306
canal.instance.master.journal.name=
canal.instance.master.position=
canal.instance.master.timestamp=
canal.instance.master.gtid=
canal.instance.master.sslMode=DISABLED
canal.instance.dbUsername=canal
canal.instance.dbPassword=$(cat /run/secrets/canal-db)
canal.instance.connectionCharset=UTF-8
canal.instance.tsdb.enable=false
canal.instance.enableDruid=false
canal.instance.filter.regex=${DB_NAME}[.]outbox
canal.instance.filter.black.regex=mysql[.]slave_.*
canal.mq.topic=example
canal.mq.partition=0
EOF
chmod 600 conf/example/instance.properties
cd bin
exec java -Xms96m -Xmx256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true -DappName=otter-canal -Dlogback.configurationFile="$PWD/../conf/logback.xml" -Dcanal.conf="$PWD/../conf/canal.properties" -cp "$PWD/../conf:$PWD/../lib/*" com.alibaba.otter.canal.deployer.CanalLauncher
