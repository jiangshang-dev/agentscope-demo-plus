#!/bin/sh
# libpag convertor script
# 用法: ./convert.sh [序列帧帧率]，例如 ./convert.sh 25
# 说明: 把 input/ 下的视频/动图/图片逐个转换成同名 .pag；序列帧目录需要帧率参数。
set -eu

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
INPUT_DIR="$SCRIPT_DIR/input"
CONVERTOR="$SCRIPT_DIR/PAGConvertor"
FRAME_RATE="${1:-25}"

if [ ! -x "$CONVERTOR" ]; then
  echo "ERROR: PAGConvertor 不存在或不可执行: $CONVERTOR" >&2
  exit 1
fi
if [ ! -d "$INPUT_DIR" ]; then
  echo "ERROR: 输入目录不存在: $INPUT_DIR" >&2
  exit 1
fi

echo "begin"
# 单个素材转换失败不中断整批（脚本开了 set -e，需要显式吞掉失败），
# 最后统一返回非 0，让调用方知道有素材没转成功。
failed=0
# 两个 glob 分别匹配普通文件和隐藏文件（.[!.]* 排除了 . 与 ..）。
for path in "$INPUT_DIR"/* "$INPUT_DIR"/.[!.]*; do
  [ -e "$path" ] || continue
  name=$(basename "$path")
  # 跳过隐藏文件（如 .DS_Store、编辑器临时文件）与已转换出的 .pag。
  case "$name" in
    .* | *.pag) continue ;;
  esac
  echo "$name"
  if [ -f "$path" ]; then
    "$CONVERTOR" "$path" || failed=1
  elif [ -d "$path" ]; then
    "$CONVERTOR" "$path" "$FRAME_RATE" || failed=1
  fi
done
echo "end"
exit $failed
