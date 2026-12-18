--
-- PostgreSQL database dump
--

\restrict Vg0HmiOEg4Wf6wlfgDPTLyD8ZG0lyb5uiJyi6aCDxy6IfrJmtAQCwCZU5FmknQg

-- Dumped from database version 17.12
-- Dumped by pg_dump version 17.12

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: public; Type: SCHEMA; Schema: -; Owner: -
--

--
-- Name: SCHEMA public; Type: COMMENT; Schema: -; Owner: -
--

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: travel_note; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.travel_note (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    title character varying(200) NOT NULL,
    content text NOT NULL,
    tags text[] DEFAULT '{}'::text[] NOT NULL,
    location character varying(200),
    status character varying(20) DEFAULT 'draft'::character varying NOT NULL,
    published_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    source_note_id character varying(64),
    note_url text,
    author_name character varying(128),
    author_id character varying(64),
    source_keyword character varying(128),
    keyword_folder character varying(64),
    liked_count integer DEFAULT 0 NOT NULL,
    collected_count integer DEFAULT 0 NOT NULL,
    comment_count integer DEFAULT 0 NOT NULL,
    share_count integer DEFAULT 0 NOT NULL,
    source character varying(32) DEFAULT 'user'::character varying NOT NULL,
    CONSTRAINT chk_note_published_at CHECK (((((status)::text = 'draft'::text) AND (published_at IS NULL)) OR (((status)::text = 'published'::text) AND (published_at IS NOT NULL)))),
    CONSTRAINT travel_note_status_check CHECK (((status)::text = ANY ((ARRAY['draft'::character varying, 'published'::character varying])::text[])))
);


--
-- Name: travel_note_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.travel_note ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.travel_note_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: travel_note_image; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.travel_note_image (
    id bigint NOT NULL,
    note_id bigint NOT NULL,
    image_url text NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);


--
-- Name: travel_note_image_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.travel_note_image ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.travel_note_image_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id bigint NOT NULL,
    username character varying(64) NOT NULL,
    nickname character varying(128) NOT NULL,
    password_hash text,
    avatar_url text,
    bio text,
    email character varying(255),
    role character varying(20) DEFAULT 'user'::character varying NOT NULL,
    status character varying(20) DEFAULT 'active'::character varying NOT NULL,
    source character varying(32) DEFAULT 'local'::character varying NOT NULL,
    source_user_id character varying(64),
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    auth_uid uuid,
    CONSTRAINT users_role_check CHECK (((role)::text = ANY ((ARRAY['user'::character varying, 'admin'::character varying])::text[]))),
    CONSTRAINT users_status_check CHECK (((status)::text = ANY ((ARRAY['active'::character varying, 'disabled'::character varying])::text[])))
);


--
-- Name: TABLE users; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.users IS '平台用户表：包含本地注册用户与虚拟作者用户';


--
-- Name: COLUMN users.password_hash; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.password_hash IS 'bcrypt 密码哈希，默认虚拟用户密码为 travel123456';


--
-- Name: COLUMN users.avatar_url; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.avatar_url IS '头像地址，虚拟作者取其笔记图片中的随机一张';


--
-- Name: COLUMN users.source; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.source IS '来源：local 本地用户 / xiaohongshu 数据集虚拟作者';


--
-- Name: COLUMN users.source_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.source_user_id IS '第三方平台用户 ID（如小红书 user_id）';


--
-- Name: COLUMN users.auth_uid; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.auth_uid IS 'Supabase Auth 用户 UUID（JWT sub）；虚拟作者为 null';


--
-- Name: users_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.users ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.users_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: travel_note_image travel_note_image_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.travel_note_image
    ADD CONSTRAINT travel_note_image_pkey PRIMARY KEY (id);


--
-- Name: travel_note travel_note_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.travel_note
    ADD CONSTRAINT travel_note_pkey PRIMARY KEY (id);


--
-- Name: users users_email_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_email_key UNIQUE (email);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: users users_source_user_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_source_user_id_key UNIQUE (source_user_id);


--
-- Name: users users_username_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_username_key UNIQUE (username);


--
-- Name: idx_travel_note_image_note_sort; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_travel_note_image_note_sort ON public.travel_note_image USING btree (note_id, sort_order, id);


--
-- Name: idx_travel_note_status_published_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_travel_note_status_published_at ON public.travel_note USING btree (status, published_at DESC);


--
-- Name: idx_travel_note_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_travel_note_user_id ON public.travel_note USING btree (user_id);


--
-- Name: uq_travel_note_source_note_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_travel_note_source_note_id ON public.travel_note USING btree (source_note_id);


--
-- Name: ux_users_auth_uid; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_users_auth_uid ON public.users USING btree (auth_uid) WHERE (auth_uid IS NOT NULL);


--
-- Name: travel_note_image fk_note_image_note; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.travel_note_image
    ADD CONSTRAINT fk_note_image_note FOREIGN KEY (note_id) REFERENCES public.travel_note(id) ON DELETE CASCADE;


--
-- Name: travel_note fk_travel_note_user; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.travel_note
    ADD CONSTRAINT fk_travel_note_user FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: travel_note; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.travel_note ENABLE ROW LEVEL SECURITY;

--
-- Name: travel_note_image; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.travel_note_image ENABLE ROW LEVEL SECURITY;

--
-- Name: travel_note_image travel_note_image_public_read; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY travel_note_image_public_read ON public.travel_note_image FOR SELECT TO authenticated, anon USING ((EXISTS ( SELECT 1
   FROM public.travel_note n
  WHERE ((n.id = travel_note_image.note_id) AND ((n.status)::text = 'published'::text)))));


--
-- Name: travel_note travel_note_public_read; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY travel_note_public_read ON public.travel_note FOR SELECT TO authenticated, anon USING (((status)::text = 'published'::text));


--
-- Name: users; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;

--
-- PostgreSQL database dump complete
--

\unrestrict Vg0HmiOEg4Wf6wlfgDPTLyD8ZG0lyb5uiJyi6aCDxy6IfrJmtAQCwCZU5FmknQg

