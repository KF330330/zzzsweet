import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import electron from 'vite-plugin-electron'
import renderer from 'vite-plugin-electron-renderer'
import path from 'path'

export default defineConfig({
  plugins: [
    react(),
    electron([
      {
        entry: 'electron/main.ts',
        onstart(options) {
          options.startup()
        },
        vite: {
          build: {
            outDir: 'dist-electron',
            rollupOptions: {
              external: ['electron'],
              output: {
                format: 'cjs',
                entryFileNames: '[name].cjs',
                // dev/prod userData 隔离 - 必须在所有模块加载前执行
                // 不能写在 main.ts 源码里：Rollup bundling 会把所有模块平铺到 bundle 顶部，
                // main.ts 的 top-level 代码反而排在最末尾，比 ApiService 等服务的实例化更晚。
                // 用 banner 强制把这段代码注入到 bundle 文件最前面。
                banner: `;(() => {
  const { app } = require('electron');
  const path = require('path');
  if (!app.isPackaged) {
    const devUserData = path.join(app.getPath('appData'), 'zzzsweet-dev');
    app.setPath('userData', devUserData);
    console.log('[Dev] userData 隔离至:', devUserData);
  }
})();`
              }
            }
          }
        }
      },
      {
        entry: 'electron/preload.ts',
        onstart(options) {
          options.reload()
        },
        vite: {
          build: {
            outDir: 'dist-electron',
            rollupOptions: {
              output: {
                format: 'cjs',
                entryFileNames: '[name].cjs'
              }
            }
          }
        }
      },
      {
        entry: 'electron/duration-picker-preload.ts',
        onstart(options) {
          options.reload()
        },
        vite: {
          build: {
            outDir: 'dist-electron',
            rollupOptions: {
              output: {
                format: 'cjs',
                entryFileNames: '[name].cjs'
              }
            }
          }
        }
      }
    ]),
    renderer()
  ],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src')
    }
  },
  build: {
    outDir: 'dist'
  }
})
