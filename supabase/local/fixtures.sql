-- 本地测试用 fixture（只用于本地 Supabase，不要执行到云端）。
-- 结构与云端 public schema 一致，仅放少量稳定数据，避免测试依赖真实数据。

truncate table public.travel_note_image, public.travel_note, public.users restart identity cascade;

insert into public.users (id, username, nickname, password_hash, email, role, status, source, auth_uid)
values
  (1, 'fixture_author_1', '山间有风', null, null, 'user', 'active', 'local', null),
  (2, 'fixture_author_2', '一颗青团', null, null, 'user', 'active', 'local', null),
  (3, 'fixture_author_3', '小岛来信', null, null, 'user', 'active', 'local', null);

select setval(pg_get_serial_sequence('public.users', 'id'), (select max(id) from public.users));

insert into public.travel_note
  (user_id, title, content, tags, location, status, published_at, source_note_id, author_name, liked_count)
values
  (1, '西湖清晨，从断桥走到苏堤', '清晨六点半的西湖几乎没有人，沿白堤慢慢走，湖面有薄雾。适合不带目的地地走一段。', array['西湖','散步','晨间'], '杭州', 'published', now() - interval '1 day', 'fixture-hz-1', '山间有风', 12),
  (1, '龙井村的茶山轻徒步', '从龙井村沿茶山小路往上走，坡度不陡，适合半天。中午吃一碗片儿川，再喝一杯当季龙井。', array['龙井','茶山','徒步'], '杭州', 'published', now() - interval '2 days', 'fixture-hz-2', '山间有风', 8),
  (2, '小河直街的慢半日', '沿河有几家咖啡店和旧书店，走累了就坐下。傍晚灯光亮起来更好看。', array['小河直街','咖啡','慢游'], '杭州', 'published', now() - interval '3 days', 'fixture-hz-3', '一颗青团', 5),
  (2, '平江路清晨散步', '早上九点前很安静，河边的评弹声和扫地声比游客更早。沿小桥和旧宅慢慢走。', array['平江路','晨间','散步'], '苏州', 'published', now() - interval '4 days', 'fixture-sz-1', '一颗青团', 16),
  (3, '苏州博物馆的几何光影', '下午的光影落在白墙和窗格上，适合慢慢逛。记得提前预约。', array['苏博','建筑','室内'], '苏州', 'published', now() - interval '5 days', 'fixture-sz-2', '小岛来信', 21),
  (3, '西街的早晨', '西街的早晨从一碗面线糊开始，店铺陆续开门，开元寺的东西塔在巷子尽头。', array['西街','早餐','步行'], '泉州', 'published', now() - interval '6 days', 'fixture-qz-1', '小岛来信', 3);

insert into public.travel_note_image (note_id, image_url, sort_order)
select id, 'https://example.com/fixtures/' || source_note_id || '.jpg', 0
from public.travel_note
where source_note_id like 'fixture-%';

insert into public.note_comments (note_id, user_id, content, created_at)
values
  (1, 2, '春天走这条路线也很舒服！', now() - interval '10 hours'),
  (1, 3, '记下啦，下次也想看西湖的日出。', now() - interval '5 hours');

update public.travel_note set comment_count = 2 where id = 1;
