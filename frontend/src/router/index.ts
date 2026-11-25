import { createRouter, createWebHashHistory } from 'vue-router'

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/', redirect: '/front' },
    {
      path: '/front',
      component: () => import('@/layouts/FrontLayout.vue'),
      children: [
        { path: '', name: 'front-home', component: () => import('@/views/dashboard/DashboardView.vue') },
        { path: 'data/:code', name: 'front-data', component: () => import('@/views/front/DataListPage.vue'), props: true },
        { path: 'view/:code', name: 'front-view', component: () => import('@/views/front/ViewListPage.vue'), props: true },
        { path: 'report/:code', name: 'front-report', component: () => import('@/views/front/ReportPage.vue'), props: true }
      ]
    },
    {
      path: '/admin',
      component: () => import('@/layouts/AdminLayout.vue'),
      redirect: '/admin/tables',
      children: [
        { path: 'tables', name: 'admin-tables', component: () => import('@/views/data-table/TableManageView.vue'), meta: { title: '数据表管理' } },
        { path: 'tables/:code', name: 'admin-table-detail', component: () => import('@/views/data-table/TableDetailView.vue'), props: true, meta: { title: '表结构配置' } },
        { path: 'form-designer/:code', name: 'admin-form-designer', component: () => import('@/views/form-designer/FormDesignerView.vue'), props: true, meta: { title: '表单设计' } },
        { path: 'list-designer/:code', name: 'admin-list-designer', component: () => import('@/views/list-designer/ListDesignerView.vue'), props: true, meta: { title: '列表设计' } },
        { path: 'buttons', name: 'admin-buttons', component: () => import('@/views/button/ButtonManageView.vue'), meta: { title: '按钮管理' } },
        { path: 'dictionaries', name: 'admin-dictionaries', component: () => import('@/views/dictionary/DictionaryView.vue'), meta: { title: '数据字典' } },
        { path: 'views', name: 'admin-views', component: () => import('@/views/view-manager/ViewManagerView.vue'), meta: { title: '视图管理' } },
        { path: 'reports', name: 'admin-reports', component: () => import('@/views/report/ReportManageView.vue'), meta: { title: '统计报表' } },
        { path: 'menus', name: 'admin-menus', component: () => import('@/views/menu/MenuManageView.vue'), meta: { title: '菜单管理' } },
        { path: 'files', name: 'admin-files', component: () => import('@/views/system/FileManageView.vue'), meta: { title: '文件管理' } },
        { path: 'system', name: 'admin-system', component: () => import('@/views/system/SystemView.vue'), meta: { title: '系统管理' } }
      ]
    }
  ]
})

export default router