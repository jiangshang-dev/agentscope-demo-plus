# 仅复用已经构建好的 PAG 镜像，不重新构建 PAG。
ARG PAG_IMAGE=aitgs-pag:1.0
FROM ${PAG_IMAGE} AS pag-tools

# 项目使用 Java 21；PAG 基础镜像中的 JDK 17 不作为应用运行时。
FROM eclipse-temurin:21-jre-jammy

ENV DEBIAN_FRONTEND=noninteractive \
    TZ=Asia/Shanghai \
    PAG_CONVERTOR=/opt/pag/PAGConvertor \
    JAVA_OPTS="-Xms512m -Xmx2g -Dfile.encoding=UTF-8"

RUN ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo "Asia/Shanghai" > /etc/timezone \
    && apt-get update \
    && apt-get install -y --no-install-recommends curl libstdc++6 zlib1g libbz2-1.0 \
    && rm -rf /var/lib/apt/lists/*

COPY --from=pag-tools /opt/pag /opt/pag

WORKDIR /data
COPY target/*.jar /data/api.jar

EXPOSE 9090

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /data/api.jar"]
