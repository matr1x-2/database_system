<template>
  <el-scrollbar height="100%" class="card-page">
    <section class="header page-card">
      <div>
        <h2>借书证管理</h2>
        <p>管理读者借书证，支持新增、修改、删除与快速检索。</p>
      </div>
      <div class="header-actions">
        <el-input
          v-model="searchText"
          placeholder="按姓名 / 部门 / 编号搜索"
          :prefix-icon="Search"
          clearable
          class="search"
        />
        <el-button type="primary" @click="openCreateDialog">新建借书证</el-button>
        <el-button @click="queryCards">刷新</el-button>
      </div>
    </section>

    <section class="grid">
      <article class="card-box page-card" v-for="card in filteredCards" :key="card.id">
        <div class="card-head">
          <div class="id">No. {{ card.id }}</div>
          <el-tag size="small" type="warning" effect="dark">{{ card.type }}</el-tag>
        </div>
        <div class="meta">
          <p><span>姓名</span>{{ card.name }}</p>
          <p><span>部门</span>{{ card.department }}</p>
        </div>
        <div class="ops">
          <el-button type="primary" text @click="openEditDialog(card)">编辑</el-button>
          <el-button type="danger" text @click="openDeleteDialog(card)">删除</el-button>
        </div>
      </article>
    </section>

    <el-dialog v-model="createVisible" title="新建借书证" width="450px" destroy-on-close>
      <el-form :model="createForm" label-width="70px">
        <el-form-item label="姓名">
          <el-input v-model="createForm.name" clearable />
        </el-form-item>
        <el-form-item label="部门">
          <el-input v-model="createForm.department" clearable />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="createForm.type" style="width: 100%">
            <el-option label="教师" value="教师" />
            <el-option label="学生" value="学生" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmCreate">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" :title="`编辑借书证 #${editForm.id || ''}`" width="450px" destroy-on-close>
      <el-form :model="editForm" label-width="70px">
        <el-form-item label="姓名">
          <el-input v-model="editForm.name" clearable />
        </el-form-item>
        <el-form-item label="部门">
          <el-input v-model="editForm.department" clearable />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="editForm.type" style="width: 100%">
            <el-option label="教师" value="教师" />
            <el-option label="学生" value="学生" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmUpdate">更新</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="deleteVisible" title="删除借书证" width="420px" destroy-on-close>
      <p>确定删除借书证 <strong>#{{ deleteTarget?.id }}</strong> 吗？</p>
      <p class="hint">如果此卡有未归还图书，后端会拒绝删除。</p>
      <template #footer>
        <el-button @click="deleteVisible = false">取消</el-button>
        <el-button type="danger" @click="confirmDelete">删除</el-button>
      </template>
    </el-dialog>
  </el-scrollbar>
</template>

<script>
import { Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import axios from 'axios'

const defaultCardForm = () => ({
  id: null,
  name: '',
  department: '',
  type: '学生',
})

export default {
  data() {
    return {
      cards: [],
      Search,
      searchText: '',
      createVisible: false,
      editVisible: false,
      deleteVisible: false,
      createForm: defaultCardForm(),
      editForm: defaultCardForm(),
      deleteTarget: null,
    }
  },
  computed: {
    filteredCards() {
      const key = this.searchText.trim().toLowerCase()
      if (!key) {
        return this.cards
      }
      return this.cards.filter((card) => {
        return (
          String(card.id).includes(key) ||
          String(card.name || '').toLowerCase().includes(key) ||
          String(card.department || '').toLowerCase().includes(key)
        )
      })
    },
  },
  methods: {
    extractError(error) {
      if (error?.response?.data?.message) {
        return error.response.data.message
      }
      return error?.message || '请求失败'
    },
    openCreateDialog() {
      this.createForm = defaultCardForm()
      this.createVisible = true
    },
    openEditDialog(card) {
      this.editForm = {
        id: card.id,
        name: card.name,
        department: card.department,
        type: card.type,
      }
      this.editVisible = true
    },
    openDeleteDialog(card) {
      this.deleteTarget = card
      this.deleteVisible = true
    },
    async confirmCreate() {
      try {
        await axios.post('/card', {
          name: this.createForm.name,
          department: this.createForm.department,
          type: this.createForm.type,
        })
        ElMessage.success('借书证新建成功')
        this.createVisible = false
        this.queryCards()
      } catch (error) {
        ElMessage.error(this.extractError(error))
      }
    },
    async confirmUpdate() {
      try {
        await axios.put('/card', {
          id: this.editForm.id,
          name: this.editForm.name,
          department: this.editForm.department,
          type: this.editForm.type,
        })
        ElMessage.success('借书证更新成功')
        this.editVisible = false
        this.queryCards()
      } catch (error) {
        ElMessage.error(this.extractError(error))
      }
    },
    async confirmDelete() {
      if (!this.deleteTarget) return
      try {
        await axios.delete('/card', { params: { cardID: this.deleteTarget.id } })
        ElMessage.success('借书证删除成功')
        this.deleteVisible = false
        this.queryCards()
      } catch (error) {
        ElMessage.error(this.extractError(error))
      }
    },
    async queryCards() {
      try {
        const { data } = await axios.get('/card')
        this.cards = Array.isArray(data) ? data : []
      } catch (error) {
        ElMessage.error(this.extractError(error))
      }
    },
  },
  mounted() {
    this.queryCards()
  },
}
</script>

<style scoped>
.card-page {
  width: 100%;
  height: calc(100vh - 140px);
}

.header {
  margin-bottom: 14px;
  padding: 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.header h2 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 1.5rem;
}

.header p {
  margin: 6px 0 0;
  color: var(--text-muted);
  font-size: 0.92rem;
}

.header-actions {
  display: flex;
  gap: 10px;
  align-items: center;
}

.search {
  width: 280px;
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 12px;
}

.card-box {
  padding: 14px;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.id {
  font-size: 1.2rem;
  font-weight: 700;
}

.meta {
  margin-top: 10px;
}

.meta p {
  display: flex;
  justify-content: space-between;
  margin: 8px 0;
  border-bottom: 1px dashed rgba(100, 116, 139, 0.3);
  padding-bottom: 5px;
}

.meta span {
  color: var(--text-muted);
}

.ops {
  margin-top: 14px;
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.hint {
  color: var(--text-muted);
  margin-top: 6px;
}

@media (max-width: 900px) {
  .header {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }

  .search {
    width: 100%;
  }

  .header-actions {
    width: 100%;
    flex-wrap: wrap;
  }
}
</style>
