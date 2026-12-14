# PAG 基础镜像：Ubuntu 22.04 + JDK 17 + PAGConvertor。
# console-server 构建时从本镜像拷贝 /opt/pag，不把本镜像当作运行基础镜像。
# 构建：docker build -t aitgs-pag:1.0.0 部署/aitgs-server/pag
# 注意：TAVPAGConvertor 里的 PAGConvertor 是 Linux arm64 程序，只能在 arm64 机器（如 Apple 芯片 Mac）上运行；
# x86 服务器需要换成 x64 版本的 TAVPAGConvertor 再构建。
FROM eclipse-temurin:17-jdk-jammy

ENV DEBIAN_FRONTEND=noninteractive

RUN ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo "Asia/Shanghai" > /etc/timezone

# 官方源在国内很慢、大包容易下载失败，换成阿里云（arm64 是 ubuntu-ports，x86 是 ubuntu），并开启重试
RUN for f in /etc/apt/sources.list /etc/apt/sources.list.d/ubuntu.sources; do \
        [ -f "$f" ] && sed -i -E 's#https?://(ports|archive|security)\.ubuntu\.com#http://mirrors.aliyun.com#g' "$f"; \
    done; \
    echo 'Acquire::Retries "5";' > /etc/apt/apt.conf.d/80-retries

# PAGConvertor 依赖 libstdc++、libz、libbz2
RUN apt-get update && apt-get install -y --no-install-recommends \
        libstdc++6 \
        zlib1g \
        libbz2-1.0 \
    && rm -rf /var/lib/apt/lists/*

# PAGConvertor 要和 H264EncoderTools 目录放在一起
COPY TAVPAGConvertor/PAGConvertor /opt/pag/PAGConvertor
COPY TAVPAGConvertor/H264EncoderTools /opt/pag/H264EncoderTools
RUN chmod +x /opt/pag/PAGConvertor /opt/pag/H264EncoderTools/H264EncoderTools

# 对应 application.yml 里 avatar.pack.convertor 的 ${PAG_CONVERTOR}
ENV PAG_CONVERTOR=/opt/pag/PAGConvertor
