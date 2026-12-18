-- 本地开发/测试用种子数据（不要在生产执行）。
-- 采用固定 UUID + upsert，保证 `supabase db reset` 可重复得到同样的开发基线。
-- 注：该行是 BASE-2 的框架验证数据；正式演示数据（含账号关联）在 AUTH-1/后续 story 中补充。

insert into public.profiles (id, nickname)
values ('11111111-1111-4111-8111-111111111111', '旅行测试员')
on conflict (id) do update
set nickname = excluded.nickname,
    updated_at = now();
