<template>
  <div class="err-page">
    <div class="code">404</div>
    <h2>页面不存在</h2>
    <p>您访问的页面可能已被移除、重命名，或暂时不可用。</p>
    <el-button type="primary" @click="$router.replace('/')">返回首页</el-button>
  </div>
</template>

<style scoped>
.err-page {
  padding: 100px 20px;
  text-align: center;
  max-width: 520px;
  margin: 0 auto;
}
.code {
  font-size: 72px;
  font-weight: 800;
  background: linear-gradient(135deg, #6366f1, #22d3ee);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  line-height: 1.1;
}
h2 {
  margin: 8px 0;
}
p {
  color: #64748b;
  line-height: 1.8;
  margin-bottom: 22px;
}
</style>
