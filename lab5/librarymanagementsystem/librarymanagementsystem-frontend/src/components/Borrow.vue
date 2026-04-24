<template>
  <el-scrollbar height="100%" class="borrow-page">
    <section class="hero page-card">
      <div>
        <h2>借还与记录</h2>
        <p>支持按借书证查询或查看全部历史，并可直接发起借书和还书操作。</p>
      </div>
      <el-button @click="loadHistory">刷新记录</el-button>
    </section>

    <section class="actions page-card">
      <el-form :inline="true" label-width="84px" class="toolbar">
        <el-form-item label="借书证ID">
          <el-input-number v-model="cardId" :min="1" :controls="false" style="width: 160px" />
        </el-form-item>
        <el-form-item label="图书ID">
          <el-input-number v-model="bookId" :min="1" :controls="false" style="width: 160px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="borrowBook">借书</el-button>
          <el-button type="warning" @click="returnBook">还书</el-button>
          <el-button @click="loadHistory">查询历史</el-button>
          <el-button @click="loadAllHistory">查询全部</el-button>
        </el-form-item>
      </el-form>

<!--
      <el-form :inline="true" class="search-row">
        <el-form-item label="搜索">
          <el-input
            v-model="searchText"
            :prefix-icon="Search"
            placeholder="按图书ID/书名/作者/时间过滤"
            clearable
            style="width: 320px"
          />
        </el-form-item>
      </el-form>
-->
    </section>

    <section class="table-wrap page-card">
      <el-table v-loading="loading" :data="filteredRows" stripe style="width: 100%">
        <el-table-column prop="cardID" label="借书证ID" width="100" />
        <el-table-column prop="bookID" label="图书ID" width="90" />
        <el-table-column prop="title" label="书名" min-width="160" />
        <el-table-column prop="author" label="作者" min-width="120" />
        <el-table-column prop="category" label="分类" width="110" />
        <el-table-column prop="borrowTime" label="借出时间" min-width="160" />
        <el-table-column prop="returnTime" label="归还时间" min-width="160" />
        <el-table-column label="状态" width="90">
          <template #default="scope">
            <el-tag :type="scope.row.returned ? 'success' : 'danger'" size="small">
              {{ scope.row.returned ? '已归还' : '未归还' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </section>
  </el-scrollbar>
</template>

<script>
import axios from 'axios'
import { ElMessage } from 'element-plus'
import { Search } from '@element-plus/icons-vue'

export default {
  data() {
    return {
      Search,
      loading: false,
      cardId: null,
      bookId: 1,
      rows: [],
      searchText: '',
    }
  },
  computed: {
    filteredRows() {
      const key = this.searchText.trim().toLowerCase()
      if (!key) {
        return this.rows
      }
      return this.rows.filter((row) => {
        return (
          String(row.bookID).includes(key) ||
          String(row.cardID).includes(key) ||
          String(row.title || '').toLowerCase().includes(key) ||
          String(row.author || '').toLowerCase().includes(key) ||
          String(row.borrowTime || '').toLowerCase().includes(key) ||
          String(row.returnTime || '').toLowerCase().includes(key)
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
    async loadHistory() {
      this.loading = true
      try {
        const params = {}
        if (this.cardId && this.cardId > 0) {
          params.cardID = this.cardId
        }
        const { data } = await axios.get('/borrow', { params })
        this.rows = Array.isArray(data) ? data : []
      } catch (error) {
        ElMessage.error(this.extractError(error))
      } finally {
        this.loading = false
      }
    },
    async loadAllHistory() {
      this.cardId = null
      await this.loadHistory()
    },
    async borrowBook() {
      if (!this.cardId || !this.bookId || this.cardId <= 0 || this.bookId <= 0) {
        ElMessage.warning('请填写有效的借书证ID和图书ID')
        return
      }

      try {
        await axios.post('/borrow', {
          cardID: this.cardId,
          bookID: this.bookId,
        })
        ElMessage.success('借书成功')
        this.loadHistory()
      } catch (error) {
        ElMessage.error(this.extractError(error))
      }
    },
    async returnBook() {
      if (!this.cardId || !this.bookId || this.cardId <= 0 || this.bookId <= 0) {
        ElMessage.warning('请填写有效的借书证ID和图书ID')
        return
      }

      try {
        await axios.put('/borrow/return', {
          cardID: this.cardId,
          bookID: this.bookId,
        })
        ElMessage.success('还书成功')
        this.loadHistory()
      } catch (error) {
        ElMessage.error(this.extractError(error))
      }
    },
  },
  watch: {
    cardId(value) {
      if (value && value > 0) {
        localStorage.setItem('borrow:lastCardId', String(value))
      } else {
        localStorage.removeItem('borrow:lastCardId')
      }
    },
  },
  mounted() {
    const savedCardId = Number(localStorage.getItem('borrow:lastCardId'))
    if (Number.isInteger(savedCardId) && savedCardId > 0) {
      this.cardId = savedCardId
    }
    this.loadHistory()
  },
}
</script>

<style scoped>
.borrow-page {
  width: 100%;
  height: calc(100vh - 140px);
}

.hero,
.actions,
.table-wrap {
  margin-bottom: 14px;
}

.hero {
  padding: 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.hero h2 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 1.5rem;
}

.hero p {
  margin: 6px 0 0;
  color: var(--text-muted);
  font-size: 0.92rem;
}

.actions {
  padding: 14px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.search-row {
  margin-top: 6px;
}

.table-wrap {
  padding: 10px;
}

@media (max-width: 900px) {
  .hero {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }
}
</style>
