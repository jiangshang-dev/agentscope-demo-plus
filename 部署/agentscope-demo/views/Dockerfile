FROM nginx:1.27

ENV TZ=Asia/Shanghai

RUN ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo "Asia/Shanghai" > /etc/timezone \
    && mkdir -p /data/html

WORKDIR /data
COPY dist/ /data/html/
COPY config/default.conf /etc/nginx/conf.d/default.conf

# 确保 .mjs 与 WebAssembly 使用正确 MIME 类型。
RUN grep -q 'mjs' /etc/nginx/mime.types \
    || sed -i '/^}/i \    application/javascript  mjs;' /etc/nginx/mime.types
RUN grep -q 'application/wasm' /etc/nginx/mime.types \
    || sed -i '/^}/i \    application/wasm        wasm;' /etc/nginx/mime.types

EXPOSE 80
