#!/usr/bin/env bash
#
# 数据库备份脚本（运维端「数据库备份恢复」页的真实执行端）
#
# 前端页面只能"发起 + 观察 + 登记"，真正跑 mysqldump 的是这个脚本。
# 用法：
#   DB_USER=root DB_PASS=xxx ./scripts/backup.sh
#   ./scripts/backup.sh --prune 7        # 备份并清理 7 天前的本地文件
#
# cron 示例（每天 02:00）：
#   0 2 * * * cd /opt/iaimp && DB_PASS=xxx ./scripts/backup.sh --prune 30 >> logs/backup.log 2>&1
#
set -euo pipefail

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_NAME="${DB_NAME:-agri_platform}"
DB_USER="${DB_USER:-root}"
DB_PASS="${DB_PASS:?请通过环境变量 DB_PASS 提供数据库密码}"
OUT_DIR="${OUT_DIR:-$(pwd)/backups}"
KEEP_DAYS=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --prune) KEEP_DAYS="${2:-0}"; shift 2 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

mkdir -p "$OUT_DIR"
STAMP="$(date +%Y%m%d_%H%M%S)"
FILE="$OUT_DIR/agri_${DB_NAME}_${STAMP}.sql.gz"

echo "[$(date '+%F %T')] 开始备份 ${DB_NAME} -> ${FILE}"

# --single-transaction：InnoDB 一致性快照，不锁表
# --default-character-set=utf8mb4：中文库必须显式指定，否则恢复时报错/乱码
MYSQL_PWD="$DB_PASS" mysqldump \
  --host="$DB_HOST" --port="$DB_PORT" --user="$DB_USER" \
  --single-transaction --quick --routines --triggers \
  --default-character-set=utf8mb4 \
  "$DB_NAME" | gzip -9 > "$FILE"

SIZE="$(du -h "$FILE" | cut -f1)"
echo "[$(date '+%F %T')] 备份完成：${FILE}（${SIZE}）"

if [[ "$KEEP_DAYS" -gt 0 ]]; then
  echo "[$(date '+%F %T')] 清理 ${KEEP_DAYS} 天前的备份"
  find "$OUT_DIR" -name 'agri_*.sql.gz' -type f -mtime "+${KEEP_DAYS}" -print -delete
fi

# 提示：备份记录需在前端「数据库备份恢复」页登记，或调用
#   POST /api/v1/system/backups  { name, size, type:"自动", status:"成功" }
# 这样页面上的"上次备份"才是真实的。
echo "[$(date '+%F %T')] 完成"
