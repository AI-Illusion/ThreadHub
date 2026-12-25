FROM elasticsearch:9.4.3
# Match the exact Elasticsearch version. Verify the official INFINI Labs release before installation.
ADD --checksum=sha256:58f577d8e3f606f9caf1cdbdf0e4e6c9ca29f7b2489bf62c071d34a994c7d583 --chown=1000:0 https://get.infini.cloud/elasticsearch/analysis-ik/9.4.3 /tmp/analysis-ik.zip
RUN bin/elasticsearch-plugin install --batch file:///tmp/analysis-ik.zip \
    && rm /tmp/analysis-ik.zip
