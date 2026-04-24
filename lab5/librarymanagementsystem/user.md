# 用户运行与验收说明

## 1. 执行后端 9 个测试

### 1.1 进入后端目录
cd "/mnt/d/desktop/fourth/Database System/homework/lab5/librarymanagementsystem"

### 1.2 运行全部 9 个测试
mvn -Dtest=LibraryTest clean test

看到以下关键信息表示通过：
- Tests run: 9
- Failures: 0
- Errors: 0
- BUILD SUCCESS

### 1.3 可选：运行单个测试
例如只跑并发借书测试：
mvn -Dtest=LibraryTest#parallelBorrowBookTest clean test


## 2. 如何开启前后端

### 2.1 前置：数据库配置
请先确认数据库已启动，并检查配置文件：
- src/main/resources/application_template.yaml

其中 host、port、db、user、password、type 要与你本机数据库一致。

### 2.2 启动后端 API（Bonus 前端依赖）
在后端目录运行：
mvn -Dexec.mainClass="ApiServer" -Dexec.cleanupDaemonThreads=false exec:java

看到 API server started at http://localhost:8000 即成功。

### 2.3 启动前端
新开一个终端，进入前端目录：
cd "/mnt/d/desktop/fourth/Database System/homework/lab5/librarymanagementsystem/librarymanagementsystem-frontend"

首次运行先安装依赖：
npm install

启动开发服务器：
npm run dev

浏览器打开：
http://localhost:5173/


## 3. 按实验文档建议检查的功能

下面清单对应后端核心功能 + Bonus 前端联调功能。

### 3.1 图书管理（Book）
- 新增图书：正常插入，返回图书 ID。
- 重复图书约束：同 category、press、author、title、publishYear 不允许重复插入。
- 单本入库与批量入库都可用。
- 调整库存：
  - 正数可加库存。
  - 负数在不小于 0 的前提下可减库存。
  - 非法图书 ID 或导致负库存要被拒绝。
- 修改图书信息：可更新分类、书名、作者、出版社、年份、价格。
- 删除图书：
  - 无未归还借阅时可删除。
  - 存在未归还借阅时应拒绝删除。
- 查询图书：支持分类/书名/作者/出版社/年份区间/价格区间筛选，支持排序。

### 3.2 借书证管理（Card）
- 新增借书证：支持学生/教师两类。
- 查询借书证列表：新增后可见。
- 编辑借书证信息：姓名、院系、类型可更新。
- 删除借书证：
  - 无未归还借阅时可删除。
  - 存在未归还借阅时应拒绝删除。

### 3.3 借还管理（Borrow）
- 借书：
  - 卡存在、书存在、库存足够时成功。
  - 同一张卡未归还前不能重复借同一本。
- 还书：
  - 只能归还当前未归还记录。
  - 归还后库存自动 +1。
- 历史查询：
  - 按 cardID 查询：返回该卡全部历史，按时间倒序。
  - 不传 cardID 查询全部历史（Bonus API 支持）。
  - 状态字段 returned、returnTime 与实际一致（未归还显示 --）。

### 3.4 并发与事务一致性
- 并发借书测试要通过（parallelBorrowBookTest）。
- 出现异常时应回滚，不产生半成功数据。

### 3.5 Bonus 前端联调检查
- Book 页面：筛选、排序、增删改、库存调整全可用。
- Card 页面：列表查询、增删改可用。
- Borrow 页面：
  - 借书、还书可用。
  - 查询历史和查询全部可用。
  - 新增记录后旧记录仍保留，不会被覆盖。
  - 切换页面再回来仍可查询到历史。
- 前后端跨域调用正常（前端请求 http://localhost:8000）。


## 4. 一套最小验收流程（建议）

1. 先跑后端 9 个测试：
mvn -Dtest=LibraryTest clean test

2. 启动后端 API：
mvn -Dexec.mainClass="ApiServer" -Dexec.cleanupDaemonThreads=false exec:java

3. 启动前端：
cd "/mnt/d/desktop/fourth/Database System/homework/lab5/librarymanagementsystem/librarymanagementsystem-frontend"
npm install
npm run dev

4. 在页面手工走一遍：
- 新增 2 本书和 2 张借书证。
- 用不同借书证各借 1 本。
- Borrow 页验证：查询全部能看到 2 条；按某 cardID 仅看到对应记录。
- 还书后状态从未归还变为已归还。
