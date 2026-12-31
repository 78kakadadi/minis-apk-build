set -euo pipefail
REPO="${1:-78kakadadi/dsh-go-port}"
BRANCH="${2:-feature/engine-port}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
  if ! gh repo view "$REPO" >/dev/null 2>&1; then
    gh repo create "$REPO" --public --description "DSH Linux 版 Android 移植内核装进 DSH Go（AGPL-3.0）" --add-readme
  fi
  gh auth setup-git
else
  : "${GITHUB_TOKEN:?需要 gh 已登录或设置 GITHUB_TOKEN}"
fi

git clone "https://github.com/$REPO.git" "$ROOT/.push-tmp" 2>/dev/null || {
  mkdir -p "$ROOT/.push-tmp" && cd "$ROOT/.push-tmp" && git init -q && git remote add origin "https://github.com/$REPO.git"
}
cd "$ROOT/.push-tmp"
git fetch origin "$BRANCH" 2>/dev/null || true
git checkout -B "$BRANCH" 2>/dev/null || git checkout "$BRANCH"
mkdir -p engine-port docs dsh-go-port .github/workflows
cp -r "$ROOT/integration/engine-port/." engine-port/
cp "$ROOT/integration/docs/engine-port-spec.md" docs/
cp "$ROOT/integration/README.md" dsh-go-port/README.md
cp "$ROOT/.github/workflows/build-engine-apk.yml" .github/workflows/build-engine-apk.yml
git add -A
git commit -m "feat(engine-port): DSH Linux 安卓移植内核 + DSH Go 集成指南 + CI 构建" || true
git push -u origin "$BRANCH"
echo "已推送：https://github.com/$REPO/tree/$BRANCH"
