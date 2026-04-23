<template>
  <div class="shell">
    <div class="ambient" />
    <el-container class="layout">
      <el-header class="header">
        <div class="brand">
          <img src="./components/icons/logo.png" alt="logo" class="logo" />
          <div>
            <h1>图书管理系统</h1>
            <p>Database System Lab Bonus Frontend</p>
          </div>
        </div>
        <el-tag type="info" effect="light">API: http://localhost:8000</el-tag>
      </el-header>

      <el-container class="content-shell">
        <el-aside class="aside">
          <el-menu
            active-text-color="#102a43"
            background-color="transparent"
            default-active="/book"
            text-color="#1f2937"
            class="menu"
            :router="true"
          >
            <el-menu-item index="/book">
              <el-icon><Reading /></el-icon>
              <span>图书管理</span>
            </el-menu-item>
            <el-menu-item index="/card">
              <el-icon><Postcard /></el-icon>
              <span>借书证管理</span>
            </el-menu-item>
            <el-menu-item index="/borrow">
              <el-icon><Tickets /></el-icon>
              <span>借还与记录</span>
            </el-menu-item>
          </el-menu>
        </el-aside>

        <el-main class="main-panel">
          <RouterView />
        </el-main>
      </el-container>
    </el-container>
  </div>
</template>

<script>
import { RouterView } from 'vue-router'

export default {
}
</script>

<style scoped>
.shell {
  position: relative;
  min-height: 100vh;
  width: 100%;
  padding: 18px;
}

.ambient {
  position: fixed;
  inset: 0;
  background:
    radial-gradient(circle at 12% 12%, rgba(31, 176, 224, 0.25), transparent 36%),
    radial-gradient(circle at 85% 22%, rgba(255, 182, 66, 0.24), transparent 35%),
    linear-gradient(145deg, #f5f9ff 0%, #f7fbfa 50%, #f9f8f1 100%);
  z-index: 0;
}

.layout {
  position: relative;
  z-index: 1;
  min-height: calc(100vh - 36px);
  border: 1px solid rgba(15, 23, 42, 0.08);
  border-radius: 20px;
  overflow: hidden;
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(6px);
  box-shadow: 0 20px 50px rgba(15, 23, 42, 0.12);
}

.header {
  height: 74px;
  padding: 0 22px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid rgba(15, 23, 42, 0.07);
  background: rgba(255, 255, 255, 0.9);
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
}

.logo {
  width: 42px;
  height: 42px;
}

.brand h1 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 1.25rem;
  color: #0f172a;
  letter-spacing: 0.4px;
}

.brand p {
  margin: 2px 0 0;
  font-size: 0.8rem;
  color: #64748b;
}

.content-shell {
  min-height: calc(100vh - 110px);
}

.aside {
  width: 220px;
  border-right: 1px solid rgba(15, 23, 42, 0.07);
  background: linear-gradient(180deg, rgba(247, 250, 255, 0.85) 0%, rgba(255, 255, 255, 0.8) 100%);
}

.menu {
  height: 100%;
  border-right: none;
  padding-top: 14px;
}

.menu :deep(.el-menu-item) {
  margin: 6px 10px;
  border-radius: 10px;
}

.menu :deep(.el-menu-item.is-active) {
  background: linear-gradient(120deg, #f6d365 0%, #fda085 100%);
  color: #102a43;
  font-weight: 700;
}

.main-panel {
  padding: 18px;
  background: transparent;
}

@media (max-width: 900px) {
  .shell {
    padding: 10px;
  }

  .layout {
    min-height: calc(100vh - 20px);
  }

  .header {
    height: 68px;
    padding: 0 14px;
  }

  .brand p {
    display: none;
  }

  .aside {
    width: 86px;
  }

  .menu :deep(.el-menu-item span) {
    display: none;
  }

  .main-panel {
    padding: 10px;
  }
}
</style>
