import { createClient } from '@supabase/supabase-js'

// 客户端只直连 Supabase Auth（D-003/D-004）。
// 本地开发默认连接 Supabase 本地栈；云端/生产通过 VITE_ 环境变量覆盖。
// publishable key 可以公开（不是 secret），此处为本地栈默认 key。
const SUPABASE_URL = import.meta.env.VITE_SUPABASE_URL ?? 'http://127.0.0.1:54321'
const SUPABASE_PUBLISHABLE_KEY =
  import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY ?? 'sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH'

export const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY)