<template>
  <div class="err-page">
    <div class="code">403</div>
    <h2>无权限访问该页面</h2>
    <p>当前账号没有访问该功能所需的权限，或该页面不在您的门店授权范围内。如需开通，请联系租户管理员调整角色权限。</p>
    <el-button type="primary" @click="$router.replace('/')">返回工作台</el-button>
  </div>
</template>

<style scoped>
.err-page {
  padding: 80px 20px;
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
