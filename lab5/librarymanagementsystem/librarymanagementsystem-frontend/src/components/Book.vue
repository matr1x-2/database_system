<template>
    <el-scrollbar height="100%" class="book-page">
        <section class="hero page-card">
            <div>
                <h2>图书管理</h2>
                <p>支持图书新增、修改、库存增减、删除和多条件查询。</p>
            </div>
            <div class="hero-actions">
                <el-button type="primary" @click="openCreateDialog">新增图书</el-button>
                <el-button @click="fetchBooks">刷新</el-button>
            </div>
        </section>

        <section class="import-panel page-card">
            <el-form :inline="true" label-width="96px" class="import-form">
                <el-form-item label="导入文件路径">
                    <el-input
                        v-model="importPath"
                        placeholder=" "
                        clearable
                        style="width: 460px"
                    />
                </el-form-item>
                <el-form-item>
                    <el-button type="success" @click="submitImport">批量导入</el-button>
                </el-form-item>
            </el-form>
            <p class="hint">支持 CSV / TSV / | 分隔文件，每行字段顺序：category, title, press, publishYear, author, price, stock（可带首列 id）。</p>
        </section>

        <section class="filters page-card">
            <el-form :inline="true" label-width="72px" class="filter-form">
                <el-form-item label="关键词">
                    <el-input v-model="filters.keyword" placeholder="按书名模糊查询" clearable />
                </el-form-item>
                <el-form-item label="分类">
                    <el-input v-model="filters.category" placeholder="分类精确匹配" clearable />
                </el-form-item>
                <el-form-item label="作者">
                    <el-input v-model="filters.author" placeholder="作者模糊匹配" clearable />
                </el-form-item>
                <el-form-item label="出版社">
                    <el-input v-model="filters.press" placeholder="出版社模糊匹配" clearable />
                </el-form-item>
                <el-form-item label="最低年份">
                    <el-input-number v-model="filters.minPublishYear" :min="0" :controls="false" />
                </el-form-item>
                <el-form-item label="最高年份">
                    <el-input-number v-model="filters.maxPublishYear" :min="0" :controls="false" />
                </el-form-item>
                <el-form-item label="最低价格">
                    <el-input-number v-model="filters.minPrice" :min="0" :precision="2" :controls="false" />
                </el-form-item>
                <el-form-item label="最高价格">
                    <el-input-number v-model="filters.maxPrice" :min="0" :precision="2" :controls="false" />
                </el-form-item>
                <el-form-item label="排序字段">
                    <el-select v-model="filters.sortBy" style="width: 148px">
                        <el-option v-for="item in sortByOptions" :key="item.value" :label="item.label" :value="item.value" />
                    </el-select>
                </el-form-item>
                <el-form-item label="排序方向">
                    <el-select v-model="filters.sortOrder" style="width: 128px">
                        <el-option label="升序" value="asc" />
                        <el-option label="降序" value="desc" />
                    </el-select>
                </el-form-item>
            </el-form>
            <div class="filter-actions">
                <el-button type="primary" @click="fetchBooks">应用筛选</el-button>
                <el-button @click="resetFilters">重置</el-button>
            </div>
        </section>

        <section class="table-panel page-card">
            <el-table v-loading="loading" :data="books" stripe style="width: 100%">
                <el-table-column prop="id" label="ID" width="78" />
                <el-table-column prop="category" label="分类" min-width="140" />
                <el-table-column prop="title" label="书名" min-width="180" />
                <el-table-column prop="author" label="作者" min-width="120" />
                <el-table-column prop="press" label="出版社" min-width="170" />
                <el-table-column prop="publishYear" label="年份" width="92" />
                <el-table-column prop="price" label="价格" width="92">
                    <template #default="scope">{{ Number(scope.row.price).toFixed(2) }}</template>
                </el-table-column>
                <el-table-column prop="stock" label="库存" width="86" />
                <el-table-column label="操作" width="250" fixed="right">
                    <template #default="scope">
                        <el-button type="primary" link @click="openEditDialog(scope.row)">编辑</el-button>
                        <el-button type="warning" link @click="openStockDialog(scope.row)">调整库存</el-button>
                        <el-button type="danger" link @click="openDeleteDialog(scope.row)">删除</el-button>
                    </template>
                </el-table-column>
            </el-table>
        </section>

        <el-dialog v-model="createVisible" title="新增图书" width="540px" destroy-on-close>
            <el-form :model="createForm" label-width="78px" class="dialog-form">
                <el-form-item label="分类"><el-input v-model="createForm.category" /></el-form-item>
                <el-form-item label="书名"><el-input v-model="createForm.title" /></el-form-item>
                <el-form-item label="出版社"><el-input v-model="createForm.press" /></el-form-item>
                <el-form-item label="年份"><el-input-number v-model="createForm.publishYear" :min="0" /></el-form-item>
                <el-form-item label="作者"><el-input v-model="createForm.author" /></el-form-item>
                <el-form-item label="价格"><el-input-number v-model="createForm.price" :min="0" :precision="2" /></el-form-item>
                <el-form-item label="库存"><el-input-number v-model="createForm.stock" :min="0" /></el-form-item>
            </el-form>
            <template #footer>
                <el-button @click="createVisible = false">取消</el-button>
                <el-button type="primary" @click="submitCreate">保存</el-button>
            </template>
        </el-dialog>

        <el-dialog v-model="editVisible" title="编辑图书" width="540px" destroy-on-close>
            <el-form :model="editForm" label-width="78px" class="dialog-form">
                <el-form-item label="图书ID"><el-input :model-value="String(editForm.id || '')" disabled /></el-form-item>
                <el-form-item label="分类"><el-input v-model="editForm.category" /></el-form-item>
                <el-form-item label="书名"><el-input v-model="editForm.title" /></el-form-item>
                <el-form-item label="出版社"><el-input v-model="editForm.press" /></el-form-item>
                <el-form-item label="年份"><el-input-number v-model="editForm.publishYear" :min="0" /></el-form-item>
                <el-form-item label="作者"><el-input v-model="editForm.author" /></el-form-item>
                <el-form-item label="价格"><el-input-number v-model="editForm.price" :min="0" :precision="2" /></el-form-item>
            </el-form>
            <template #footer>
                <el-button @click="editVisible = false">取消</el-button>
                <el-button type="primary" @click="submitEdit">更新</el-button>
            </template>
        </el-dialog>

        <el-dialog v-model="stockVisible" title="调整库存" width="420px" destroy-on-close>
            <el-form :model="stockForm" label-width="80px">
                <el-form-item label="图书ID"><el-input :model-value="String(stockForm.bookId || '')" disabled /></el-form-item>
                <el-form-item label="变动值">
                    <el-input-number v-model="stockForm.deltaStock" :step="1" />
                </el-form-item>
            </el-form>
            <p class="hint">提示：支持负数，例如 -1 表示减少库存 1 本。</p>
            <template #footer>
                <el-button @click="stockVisible = false">取消</el-button>
                <el-button type="warning" @click="submitStock">确认调整</el-button>
            </template>
        </el-dialog>

        <el-dialog v-model="deleteVisible" title="删除图书" width="420px" destroy-on-close>
            <p>确认删除图书 <strong>{{ deleteTarget?.id }}</strong>：{{ deleteTarget?.title }} 吗？</p>
            <p class="hint">若有未归还记录，后端会拒绝删除。</p>
            <template #footer>
                <el-button @click="deleteVisible = false">取消</el-button>
                <el-button type="danger" @click="submitDelete">删除</el-button>
            </template>
        </el-dialog>
    </el-scrollbar>
</template>

<script>
import axios from 'axios'
import { ElMessage } from 'element-plus'

const defaultBookForm = () => ({
    id: null,
    category: '',
    title: '',
    press: '',
    publishYear: new Date().getFullYear(),
    author: '',
    price: 0,
    stock: 0,
})

export default {
    data() {
        return {
            loading: false,
            books: [],
            sortByOptions: [
                { label: '图书ID', value: 'book_id' },
                { label: '分类', value: 'category' },
                { label: '书名', value: 'title' },
                { label: '出版社', value: 'press' },
                { label: '出版年份', value: 'publish_year' },
                { label: '作者', value: 'author' },
                { label: '价格', value: 'price' },
                { label: '库存', value: 'stock' },
            ],
            filters: {
                keyword: '',
                category: '',
                author: '',
                press: '',
                minPublishYear: null,
                maxPublishYear: null,
                minPrice: null,
                maxPrice: null,
                sortBy: 'book_id',
                sortOrder: 'asc',
            },
            createVisible: false,
            editVisible: false,
            stockVisible: false,
            deleteVisible: false,
            importPath: '',
            createForm: defaultBookForm(),
            editForm: defaultBookForm(),
            stockForm: {
                bookId: null,
                deltaStock: 1,
            },
            deleteTarget: null,
        }
    },
    methods: {
        extractError(error) {
            if (error?.response?.data?.message) {
                return error.response.data.message
            }
            return error?.message || '请求失败'
        },
        buildQueryParams() {
            const params = {
                sortBy: this.filters.sortBy,
                sortOrder: this.filters.sortOrder,
            }
            if (this.filters.keyword) params.title = this.filters.keyword
            if (this.filters.category) params.category = this.filters.category
            if (this.filters.author) params.author = this.filters.author
            if (this.filters.press) params.press = this.filters.press
            if (this.filters.minPublishYear !== null) params.minPublishYear = this.filters.minPublishYear
            if (this.filters.maxPublishYear !== null) params.maxPublishYear = this.filters.maxPublishYear
            if (this.filters.minPrice !== null) params.minPrice = this.filters.minPrice
            if (this.filters.maxPrice !== null) params.maxPrice = this.filters.maxPrice
            return params
        },
        async fetchBooks() {
            this.loading = true
            try {
                const { data } = await axios.get('/book', { params: this.buildQueryParams() })
                this.books = Array.isArray(data) ? data : []
            } catch (error) {
                ElMessage.error(this.extractError(error))
            } finally {
                this.loading = false
            }
        },
        resetFilters() {
            this.filters = {
                keyword: '',
                category: '',
                author: '',
                press: '',
                minPublishYear: null,
                maxPublishYear: null,
                minPrice: null,
                maxPrice: null,
                sortBy: 'book_id',
                sortOrder: 'asc',
            }
            this.fetchBooks()
        },
        openCreateDialog() {
            this.createForm = defaultBookForm()
            this.createVisible = true
        },
        async submitCreate() {
            try {
                await axios.post('/book', {
                    category: this.createForm.category,
                    title: this.createForm.title,
                    press: this.createForm.press,
                    publishYear: this.createForm.publishYear,
                    author: this.createForm.author,
                    price: this.createForm.price,
                    stock: this.createForm.stock,
                })
                ElMessage.success('图书新增成功')
                this.createVisible = false
                this.fetchBooks()
            } catch (error) {
                ElMessage.error(this.extractError(error))
            }
        },
        openEditDialog(row) {
            this.editForm = {
                id: row.id,
                category: row.category,
                title: row.title,
                press: row.press,
                publishYear: row.publishYear,
                author: row.author,
                price: row.price,
                stock: row.stock,
            }
            this.editVisible = true
        },
        async submitEdit() {
            try {
                await axios.put('/book', {
                    id: this.editForm.id,
                    category: this.editForm.category,
                    title: this.editForm.title,
                    press: this.editForm.press,
                    publishYear: this.editForm.publishYear,
                    author: this.editForm.author,
                    price: this.editForm.price,
                    stock: this.editForm.stock,
                })
                ElMessage.success('图书信息更新成功')
                this.editVisible = false
                this.fetchBooks()
            } catch (error) {
                ElMessage.error(this.extractError(error))
            }
        },
        openStockDialog(row) {
            this.stockForm = {
                bookId: row.id,
                deltaStock: 1,
            }
            this.stockVisible = true
        },
        async submitStock() {
            try {
                await axios.post('/book/stock', {
                    bookId: this.stockForm.bookId,
                    deltaStock: this.stockForm.deltaStock,
                })
                ElMessage.success('库存调整成功')
                this.stockVisible = false
                this.fetchBooks()
            } catch (error) {
                ElMessage.error(this.extractError(error))
            }
        },
        openDeleteDialog(row) {
            this.deleteTarget = row
            this.deleteVisible = true
        },
        async submitImport() {
            const path = (this.importPath || '').trim()
            if (!path) {
                ElMessage.warning('请输入导入文件路径')
                return
            }

            try {
                const { data } = await axios.post('/book/import', { path })
                const imported = data?.imported ?? 0
                ElMessage.success(`批量导入成功，共导入 ${imported} 本图书`)
                this.fetchBooks()
            } catch (error) {
                ElMessage.error(this.extractError(error))
            }
        },
        async submitDelete() {
            if (!this.deleteTarget) return
            try {
                await axios.delete('/book', { params: { id: this.deleteTarget.id } })
                ElMessage.success('图书删除成功')
                this.deleteVisible = false
                this.fetchBooks()
            } catch (error) {
                ElMessage.error(this.extractError(error))
            }
        },
    },
    mounted() {
        this.fetchBooks()
    },
}
</script>

<style scoped>
.book-page {
    width: 100%;
    height: calc(100vh - 140px);
}

.hero,
.import-panel,
.filters,
.table-panel {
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

.hero-actions {
    display: flex;
    gap: 10px;
}

.filters {
    padding: 14px;
}

.import-panel {
    padding: 14px;
}

.import-form {
    display: flex;
    flex-wrap: wrap;
    row-gap: 8px;
}

.filter-form {
    display: flex;
    flex-wrap: wrap;
    row-gap: 8px;
}

.filter-actions {
    margin-top: 8px;
}

.table-panel {
    padding: 10px;
}

.dialog-form {
    padding-right: 10px;
}

.hint {
    color: var(--text-muted);
    margin-top: 4px;
}

@media (max-width: 900px) {
    .hero {
        flex-direction: column;
        align-items: flex-start;
        gap: 12px;
    }

    .book-page {
        height: calc(100vh - 124px);
    }
}
</style>