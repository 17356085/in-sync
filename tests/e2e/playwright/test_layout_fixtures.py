"""Frontend layout/keyboard checks with intercepted fixtures; no backend acceptance."""

from __future__ import annotations

import base64
import hashlib
import json
import os
from pathlib import Path
from urllib.parse import parse_qs, urlparse

import pytest
from playwright.sync_api import Page, Route, expect

from tests.conftest import BASE_URL


LONG_TITLE = "一起分享最近的阅读与编程心得" + "LongUnbrokenCommunityTitle" * 12
USER = {"id": 901, "username": "community-member", "nickname": "非常长的社区成员昵称" * 5}
THREAD = {
    "id": 41, "title": LONG_TITLE, "content": "社区里的长内容测试。", "authorId": 901,
    "authorUsername": USER["username"], "authorNickname": USER["nickname"],
    "sectionId": 3, "sectionName": "编程", "replyCount": 0, "viewCount": 24,
    "likeCount": 2, "createdAt": "2026-10-18T08:00:00Z", "tags": ["编程"],
}


def install_fixtures(page: Page, authenticated: bool = True, dark: bool = False) -> None:
    page.add_init_script("localStorage.setItem('theme', %r)" % ("dark" if dark else "light"))
    if authenticated:
        page.add_init_script(
            "localStorage.setItem('accessToken', 'ui-fixture-token');"
            "localStorage.setItem('currentUser', JSON.stringify(%s));" % json.dumps(USER)
        )

    def respond(route: Route) -> None:
        parsed = urlparse(route.request.url)
        endpoint = parsed.path.split("/api/v1", 1)[-1]
        query = parse_qs(parsed.query)
        size = int(query.get("size", ["20"])[0])
        payload = {"items": [], "page": 1, "size": size, "total": 0}
        status = 200
        if endpoint == "/sections":
            payload.update(items=[{"id": 3, "name": "编程", "slug": "coding"}], total=1)
        elif endpoint in ("/threads", "/threads/ranking"):
            payload.update(items=[THREAD], total=1)
        elif endpoint == "/threads/41":
            payload = {**THREAD, "content": ("手机阅读时，正文需要有清晰的行距和稳定的操作位置。\n\n" * 35)}
        elif endpoint == "/threads/41/like":
            payload = {"liked": False, "likeCount": 2, "threadId": 41}
        elif endpoint == "/threads/41/bookmark":
            payload = {"bookmarked": False}
        elif endpoint == "/ai/summary/41":
            payload = {"summary": "移动端阅读体验测试。", "status": "COMPLETED"}
        elif endpoint == "/threads/41/posts":
            pass
        elif endpoint == "/users/me" or endpoint == "/users/901/profile":
            payload = {**USER, "bio": "", "homepageUrl": "", "location": "", "avatarUrl": ""}
        elif endpoint == "/admin/me":
            status = 403
        elif endpoint == "/notifications":
            payload.update(unreadCount=0)
        elif endpoint not in ("/tags/popular",):
            status = 404
        route.fulfill(status=status, json=payload)

    page.route("**/api/v1/**", respond)
    page.route("https://api.dicebear.com/**", lambda route: route.fulfill(
        content_type="image/svg+xml",
        body='<svg xmlns="http://www.w3.org/2000/svg" width="32" height="32"><rect width="32" height="32" fill="#1d4ed8"/></svg>',
    ))


def assert_header_fits(page: Page, width: int) -> None:
    assert page.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")
    for control in page.locator("header button:visible, header a:visible, header input:visible").all():
        box = control.bounding_box()
        assert box and box["x"] >= -1 and box["x"] + box["width"] <= width + 1, control.inner_text()


@pytest.mark.ui
@pytest.mark.parametrize("width", (390, 1440))
def test_profile_bio_edits_and_saves_markdown_in_the_visual_surface(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page)
    saved = {**USER, "bio": "## 初次见面\n\n这是 **同频**。", "homepageUrl": "", "location": "", "avatarUrl": ""}
    updates = []

    def profile(route: Route) -> None:
        if route.request.method == "PATCH":
            updates.append(route.request.post_data_json)
            saved.update(updates[-1])
        route.fulfill(json=saved)

    page.route("**/api/v1/users/me", profile)
    page.goto(BASE_URL + "/settings")
    bio = page.get_by_role("textbox", name="个人简介", exact=True)
    expect(bio).to_be_visible(timeout=12000)
    expect(bio.locator(".cm-md-heading-2")).to_have_text("初次见面")
    expect(bio.locator(".cm-md-strong")).to_have_text("同频")
    page.get_by_role("button", name="编辑 Markdown 源码", exact=True).click()
    expected = "## 最近在读\n\n**一本新书**。"
    bio.fill(expected)
    page.get_by_role("button", name="返回排版编辑", exact=True).click()
    bio.press("Control+End")
    bio.press("End")
    page.keyboard.insert_text(" 欢迎交流。")
    expected += " 欢迎交流。"
    page.get_by_role("button", name="保存资料", exact=True).click()
    expect(page.get_by_role("status").filter(has_text="保存成功")).to_be_visible()
    assert updates and updates[-1]["bio"] == expected
    expect(bio.locator(".cm-md-heading-2")).to_have_text("最近在读")
    expect(bio.locator(".cm-md-strong")).to_have_text("一本新书")
    assert_header_fits(page, width)


@pytest.mark.ui
def test_unsaved_settings_use_in_app_confirmation(page: Page) -> None:
    page.set_viewport_size({"width": 1440, "height": 900})
    install_fixtures(page)
    native_dialogs = []

    def dismiss_unexpected(dialog):
        native_dialogs.append(dialog.type)
        dialog.dismiss()

    page.on("dialog", dismiss_unexpected)
    page.goto(BASE_URL + "/settings")
    nickname = page.get_by_role("textbox", name="昵称", exact=True)
    expect(nickname).to_have_value(USER["nickname"])
    nickname.fill("未保存的昵称")
    tab = page.get_by_role("button", name="通知管理", exact=True)
    tab.click()
    dialog = page.get_by_role("dialog").filter(has_text="未保存")
    expect(dialog).to_be_visible()
    page.keyboard.press("Escape")
    expect(dialog).to_have_count(0)
    expect(nickname).to_have_value("未保存的昵称")
    expect(tab).to_be_enabled()
    page.locator(".community-sidebar-scroll").get_by_role("link", name="发现", exact=True).click()
    expect(dialog).to_be_visible()
    dialog.get_by_role("button", name="放弃更改", exact=True).click()
    expect(page).to_have_url(BASE_URL + "/discover")
    page.goto(BASE_URL + "/settings")
    expect(nickname).to_have_value(USER["nickname"])
    nickname.fill("刷新前未保存的昵称")
    page.reload()
    expect(nickname).to_have_value(USER["nickname"])
    assert not native_dialogs


@pytest.mark.ui
def test_expired_session_shows_in_app_notice_with_login_action(page: Page) -> None:
    page.set_viewport_size({"width": 1440, "height": 900})
    install_fixtures(page)
    native_dialogs = []

    def dismiss_unexpected(dialog):
        native_dialogs.append(dialog.type)
        dialog.dismiss()

    page.on("dialog", dismiss_unexpected)
    page.route("**/api/v1/users/me", lambda route: route.fulfill(status=401, json={}))
    page.goto(BASE_URL + "/settings")
    notice = page.get_by_role("complementary", name="登录提醒")
    expect(notice.get_by_role("status")).to_have_text("登录已过期")
    notice.get_by_role("button", name="重新登录", exact=True).click()
    expect(page.get_by_role("dialog", name="登录 同频")).to_be_visible()
    assert not native_dialogs


@pytest.mark.ui
@pytest.mark.parametrize(("channels", "code_label"), (([], None), (["email"], "邮箱验证码"), (["phone"], "短信登录")))
def test_login_shows_only_the_advertised_code_methods(page: Page, channels: list[str], code_label: str | None) -> None:
    page.set_viewport_size({"width": 390, "height": 844})
    install_fixtures(page, authenticated=False)
    page.route("**/api/v1/auth/login-options", lambda route: route.fulfill(json={
        "codeChannels": channels,
        "oauthProviders": [],
    }))
    page.goto(BASE_URL + "/discover?login=1")
    dialog = page.get_by_role("dialog", name="登录 同频")
    expect(dialog.get_by_label("密码", exact=True)).to_be_visible()
    expect(dialog.get_by_role("button", name="扫码登录", exact=True)).to_be_visible()
    code = dialog.get_by_test_id("auth-login-code-method")
    if code_label:
        expect(code).to_have_text(code_label)
        code.click()
        expect(dialog.get_by_label("验证码", exact=True)).to_be_visible()
        expect(dialog.get_by_label("邮箱" if channels == ["email"] else "手机号", exact=True)).to_be_visible()
        expect(dialog.get_by_test_id("auth-login-channel-toggle")).to_have_count(0)
    else:
        expect(code).to_have_count(0)


OAUTH_BUTTONS = {"github": "GitHub", "google": "Google", "wechat": "微信", "apple": "Apple"}


@pytest.mark.ui
@pytest.mark.parametrize("provider", OAUTH_BUTTONS)
def test_oauth_provider_matches_advertised_option_and_callback(page: Page, provider: str) -> None:
    page.set_viewport_size({"width": 390, "height": 844})
    install_fixtures(page, authenticated=False)
    page.route("**/api/v1/auth/login-options", lambda route: route.fulfill(json={
        "codeChannels": [], "oauthProviders": [provider],
    }))

    def authorize(route: Route) -> None:
        route.fulfill(status=302, headers={
            "Location": f"{BASE_URL}/auth/oauth/callback?status=success&provider={provider}&code=fixture-code",
        })

    page.route("**/api/v1/auth/oauth/authorize?**", authorize)
    page.route("**/api/v1/auth/oauth/exchange", lambda route: route.fulfill(json={
        "accessToken": "ui-fixture-token", "user": USER,
    }))

    page.goto(BASE_URL + "/discover?login=1")
    dialog = page.get_by_role("dialog", name="登录 同频")
    buttons = {key: dialog.get_by_role("button", name=f"{name} 登录", exact=True)
               for key, name in OAUTH_BUTTONS.items()}
    for key, button in buttons.items():
        if key == provider:
            expect(button).to_be_enabled()
        else:
            expect(button).to_be_disabled()

    with page.expect_request("**/api/v1/auth/oauth/authorize?**") as authorize_request:
        with page.expect_request("**/api/v1/auth/oauth/exchange") as exchange_request:
            buttons[provider].click()
    query = parse_qs(urlparse(authorize_request.value.url).query)
    assert query["provider"] == [provider]
    assert query["code_challenge_method"] == ["S256"]
    exchange = exchange_request.value.post_data_json
    assert exchange["code"] == "fixture-code"
    digest = hashlib.sha256(exchange["codeVerifier"].encode()).digest()
    assert query["code_challenge"] == [base64.urlsafe_b64encode(digest).decode().rstrip("=")]
    page.wait_for_function("location.pathname === '/discover' || !!document.querySelector('.auth-callback-panel:not([data-state=processing])')")
    error_panel = page.locator(".auth-callback-panel[data-state=error]")
    assert not error_panel.count(), error_panel.inner_text()
    page.wait_for_url(BASE_URL + "/discover", timeout=7000)
    assert page.evaluate("localStorage.getItem('accessToken')") == "ui-fixture-token"
    assert page.evaluate("sessionStorage.getItem('oauthBrowserProof')") is None


@pytest.mark.ui
@pytest.mark.parametrize("width", (390, 1920))
def test_discover_filter_bar_keeps_content_and_keyboard_focus(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page, authenticated=False)
    page.goto(BASE_URL + "/discover?sectionId=3&q=社区&tag=编程")
    main = page.locator("main")
    section = main.get_by_role("button", name="清除分区筛选：编程", exact=True)
    search = main.get_by_role("button", name="清除搜索筛选：社区", exact=True)
    tag = main.get_by_role("button", name="清除标签筛选：编程", exact=True)
    expect(main.get_by_role("heading", name="搜索帖子")).to_have_class("sr-only")
    expect(section).to_be_visible()
    expect(main.get_by_text(LONG_TITLE, exact=True)).to_be_visible()
    expect(main.locator(".thread-list-row__meta").get_by_text("编程", exact=True)).to_have_count(0)
    expect(main.get_by_role("navigation", name="帖子分页")).to_have_count(0)
    expect(main.locator(".discover-sidebar .sidebar-section")).to_have_count(0)
    actions = main.locator(".discover-actions").bounding_box()
    stream = main.locator(".discover-stream").bounding_box()
    grid = main.locator(".discover-grid").bounding_box()
    assert actions and stream and abs(actions["x"] + actions["width"] - stream["x"] - stream["width"]) < 2
    assert grid and abs(grid["width"] - stream["width"]) < 2

    section.focus()
    section.press("Enter")
    expect(section).to_have_count(0)
    expect(search).to_be_focused()
    query = parse_qs(urlparse(page.url).query)
    assert query == {"q": ["社区"], "tag": ["编程"], "page": ["1"]}
    search.press("Enter")
    expect(tag).to_be_focused()
    tag.press("Enter")
    expect(main.get_by_role("navigation", name="发现快捷入口").get_by_role("link", name="分区")).to_be_focused()
    assert_header_fits(page, width)


@pytest.mark.ui
@pytest.mark.parametrize(("kind", "title", "width"), (("threads", "我的帖子", 390), ("posts", "我的评论", 1440)))
def test_owned_content_search_and_filters_share_a_toolbar(page: Page, kind: str, title: str, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page)
    endpoint = f"**/api/v1/users/me/{kind}?**"
    page.route(endpoint, lambda route: route.fulfill(json={"items": [], "total": 0, "page": 1, "size": 20}))
    page.goto(BASE_URL + f"/my/{kind}")
    main = page.locator("main")
    expect(main.get_by_role("heading", name=title, exact=True)).to_have_class("sr-only")
    toolbar = main.locator("form.ui-toolbar")
    search = toolbar.get_by_role("textbox", name=f"搜索{title}", exact=True)
    expect(toolbar.get_by_role("combobox", name="按分区筛选")).to_be_visible()
    search.fill("纸飞机")
    with page.expect_request(endpoint) as pending:
        search.press("Enter")
    assert parse_qs(urlparse(pending.value.url).query)["q"] == ["纸飞机"]
    assert_header_fits(page, width)


@pytest.mark.ui
@pytest.mark.parametrize("width", (320, 390, 768, 1024, 1280))
@pytest.mark.parametrize("dark", (False, True))
@pytest.mark.parametrize("path", ("/discover", "/ranking", "/threads/new"))
def test_content_and_header_fit(page: Page, width: int, dark: bool, path: str) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page, dark=dark)
    page.goto(BASE_URL + path, wait_until="networkidle")
    if path != "/threads/new":
        expect(page.locator("main").get_by_text(LONG_TITLE, exact=True)).to_be_visible()
    else:
        expect(page.get_by_role("textbox", name="帖子正文", exact=True)).to_be_visible()
    output = os.getenv("TEST_LAYOUT_ARTIFACTS")
    if output:
        target = Path(output)
        target.mkdir(parents=True, exist_ok=True)
        page.screenshot(path=str(target / f"{path.strip('/').replace('/', '-')}-{width}-{'dark' if dark else 'light'}.png"), full_page=True)
    assert_header_fits(page, width)


@pytest.mark.ui
@pytest.mark.parametrize(("width", "height"), (
    (390, 844), (768, 900), (1024, 768), (1280, 800), (1920, 1080), (2560, 1440),
))
def test_writing_canvas_occupies_most_of_the_first_screen(page: Page, width: int, height: int) -> None:
    page.set_viewport_size({"width": width, "height": height})
    install_fixtures(page)
    page.goto(BASE_URL + "/threads/new")
    canvas = page.get_by_role("textbox", name="帖子正文", exact=True)
    expect(canvas).to_be_visible(timeout=12000)
    box = canvas.bounding_box()
    assert box
    assert box["width"] >= width * (0.65 if width >= 1920 else 0.78)
    assert min(box["height"], height - box["y"]) >= height * 0.48
    publish = page.get_by_role("button", name="发布", exact=True)
    expect(publish).to_have_count(1)
    publish.scroll_into_view_if_needed()
    expect(publish).to_be_in_viewport()
    assert publish.evaluate("""button => {
        const bounds = button.getBoundingClientRect()
        const settings = document.querySelector('.thread-write-meta-grid').getBoundingClientRect()
        const footer = button.closest('.thread-write-submit-row')
        return getComputedStyle(footer).position === 'static'
            && Math.abs(bounds.right - settings.right) <= 1
            && bounds.top > settings.bottom
            && button.contains(document.elementFromPoint(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2))
    }""")
    assert_header_fits(page, width)


@pytest.mark.ui
@pytest.mark.parametrize("width", (1440, 1920, 2560))
def test_discover_keeps_the_discussion_flow_and_a_separate_context_column(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 1080})
    install_fixtures(page)
    page.route("**/api/v1/threads?*", lambda route: route.fulfill(json={
        "items": [THREAD, {**THREAD, "id": 42, "title": "另一篇社区帖子"}],
        "total": 2,
        "page": 1,
        "size": 10,
    }))
    page.goto(BASE_URL + "/discover")
    rows = page.locator(".discover-page .ui-list-row")
    expect(rows).to_have_count(2)
    first, second = (row.bounding_box() for row in rows.all())
    context = page.get_by_role("complementary", name="讨论索引").bounding_box()
    assert first and second and context
    assert first["x"] == second["x"] and first["y"] < second["y"]
    assert first["x"] + first["width"] < context["x"]
    assert first["width"] >= (first["width"] + context["width"]) * 0.72
    assert 200 <= context["width"] <= 310
    shell = page.locator(".community-layout").bounding_box()
    assert shell and 1200 <= shell["width"] <= 1680
    assert shell["x"] >= width * (0.10 if width >= 1920 else 0.06)
    right_margin = width - shell["x"] - shell["width"]
    assert abs(shell["x"] - right_margin) <= 20  # A vertical scrollbar can occupy one side.
    header = page.locator("header .community-shell").bounding_box()
    assert header and abs(header["x"] - shell["x"]) <= 1
    assert abs(header["width"] - shell["width"]) <= 1
    assert_header_fits(page, width)


@pytest.mark.ui
@pytest.mark.parametrize(("width", "height"), ((1440, 900), (1920, 1080)))
def test_desktop_sidebar_keeps_coordinates_through_thread_navigation(page: Page, width: int, height: int) -> None:
    page.set_viewport_size({"width": width, "height": height})
    install_fixtures(page)
    page.goto(BASE_URL + "/discover")

    sidebar = page.locator(".community-sidebar-scroll")
    row_link = page.locator(".discover-thread").get_by_role("link", name=LONG_TITLE, exact=True)
    expect(sidebar).to_be_visible()
    expect(row_link).to_be_visible()
    discover_box = sidebar.bounding_box()
    assert discover_box

    row_link.click()
    expect(page).to_have_url(BASE_URL + "/threads/41")
    expect(page.get_by_role("heading", name=LONG_TITLE, exact=True)).to_be_visible()
    expect(sidebar).to_be_visible()
    detail_box = sidebar.bounding_box()
    assert detail_box

    page.go_back()
    expect(page).to_have_url(BASE_URL + "/discover")
    expect(page.locator(".discover-thread").get_by_role("link", name=LONG_TITLE, exact=True)).to_be_visible()
    expect(sidebar).to_be_visible()
    back_box = sidebar.bounding_box()
    assert back_box

    for stage, box in (("thread detail", detail_box), ("browser Back", back_box)):
        assert abs(box["x"] - discover_box["x"]) <= 1, stage
        assert abs(box["width"] - discover_box["width"]) <= 1, stage


@pytest.mark.ui
@pytest.mark.parametrize("width", (390, 1440))
def test_discover_post_row_is_an_anchor_with_independent_metadata_links(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page)
    page.route("**/api/v1/threads?*", lambda route: route.fulfill(json={
        "items": [{**THREAD, "title": "一篇 [社区](https://example.test) 帖子"}],
        "total": 1, "page": 1, "size": 10,
    }))
    page.goto(BASE_URL + "/discover")
    row = page.locator(".discover-thread").first
    link = row.get_by_role("link", name="一篇 社区 帖子")
    expect(link).to_have_attribute("href", "/threads/41")
    expect(row.locator(".thread-list-row__open")).to_be_visible()
    author = row.locator('a[href="/users/901"]')
    author.click()
    expect(page).to_have_url(BASE_URL + "/users/901")
    page.goto(BASE_URL + "/discover")
    row.get_by_role("link", name="#编程").click()
    assert parse_qs(urlparse(page.url).query)["tag"] == ["编程"]
    page.goto(BASE_URL + "/discover")
    excerpt = row.locator(".thread-list-row__excerpt").bounding_box()
    assert excerpt
    page.mouse.click(excerpt["x"] + 8, excerpt["y"] + excerpt["height"] / 2)
    expect(page).to_have_url(BASE_URL + "/threads/41")
    page.goto(BASE_URL + "/discover")
    link.focus()
    link.press("Enter")
    expect(page).to_have_url(BASE_URL + "/threads/41")


@pytest.mark.ui
def test_empty_discover_background_covers_the_visible_content_column(page: Page) -> None:
    page.set_viewport_size({"width": 1920, "height": 1080})
    install_fixtures(page)
    page.route("**/api/v1/threads?*", lambda route: route.fulfill(json={
        "items": [], "total": 0, "page": 1, "size": 10,
    }))
    page.goto(BASE_URL + "/discover?q=暂无结果")
    empty = page.locator(".discover-empty")
    expect(empty.get_by_role("heading", name="暂无帖子")).to_be_visible()
    box = empty.bounding_box()
    assert box and box["y"] + box["height"] >= 1080 - 60
    assert_header_fits(page, 1920)


@pytest.mark.ui
@pytest.mark.parametrize("width", (390, 1440))
def test_personal_post_lists_share_the_discover_row_affordance(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page)
    image_path = "/fixture-thread-thumbnail.svg"
    comment_image_path = "/fixture-comment-thumbnail.svg"
    for path in (image_path, comment_image_path):
        page.route(f"**{path}", lambda route: route.fulfill(
            content_type="image/svg+xml",
            body='<svg xmlns="http://www.w3.org/2000/svg" width="120" height="96"><rect width="120" height="96"/></svg>',
        ))
    title = "一封来自同频的来信"
    pictured_thread = {**THREAD, "title": title, "content": f"周末的摄影记录。\n\n![相机]({image_path})"}
    pictured_comment = {
        "id": 17, "threadId": 41, "threadTitle": title, "createdAt": THREAD["createdAt"],
        "contentMd": f"我的评论正文。\n\n![甜点]({comment_image_path})",
    }
    page.route("**/api/v1/threads?*", lambda route: route.fulfill(json={
        "items": [pictured_thread], "total": 1, "page": 1, "size": 10,
    }))
    page.route("**/api/v1/threads/41", lambda route: route.fulfill(json=pictured_thread))
    page.add_init_script("""localStorage.setItem("recent_visits_v1:901", JSON.stringify([{
        path: "/threads/41", id: 41, title: "一封来自同频的来信", sectionId: 3,
        sectionName: "编程", ts: Date.now()
    }]))""")
    page.route("**/api/v1/users/me/bookmarks?*", lambda route: route.fulfill(json={
        "items": [{"threadId": 41, "title": title, "sectionName": "编程", "bookmarkedAt": THREAD["createdAt"],
                   "content": pictured_thread["content"]}],
        "total": 1, "page": 1, "size": 10,
    }))
    page.route("**/api/v1/users/me/threads?*", lambda route: route.fulfill(json={
        "items": [pictured_thread], "total": 1, "page": 1, "size": 10,
    }))
    page.route("**/api/v1/users/me/posts?*", lambda route: route.fulfill(json={
        "items": [pictured_comment], "total": 1, "page": 1, "size": 10,
    }))
    page.goto(BASE_URL + "/discover")
    discover_image = page.locator(".thread-list-thumbnail img")
    expect(discover_image).to_be_visible()
    discover_box = discover_image.bounding_box()
    assert discover_box
    for path in ("/history", "/my/bookmarks", "/my/threads", "/my/posts"):
        page.goto(BASE_URL + path)
        row = page.locator(".thread-list-row")
        target = "/threads/41#post-17" if path == "/my/posts" else "/threads/41"
        expect(row.get_by_role("link", name=title)).to_have_attribute("href", target)
        expect(row.locator(".thread-list-row__open")).to_be_visible()
        expect(row.locator(".thread-list-row__excerpt")).to_have_text("我的评论正文。" if path == "/my/posts" else "周末的摄影记录。")
        thumbnail = row.locator(".thread-list-thumbnail img")
        expect(thumbnail).to_have_attribute("src", comment_image_path if path == "/my/posts" else image_path)
        assert thumbnail.evaluate("async image => { await image.decode(); return image.naturalWidth > 0 }")
        image_box = thumbnail.bounding_box()
        assert image_box and abs(image_box["width"] - discover_box["width"]) < 1
        assert_header_fits(page, width)
        page.mouse.click(image_box["x"] + image_box["width"] / 2, image_box["y"] + image_box["height"] / 2)
        expect(page).to_have_url(BASE_URL + target)


@pytest.mark.ui
@pytest.mark.parametrize("width", (390, 1920))
def test_comment_images_remain_compact_without_cropping(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page)
    page.route("**/api/v1/threads/41/posts?*", lambda route: route.fulfill(json={
        "items": [{"id": 71, "threadId": 41, "authorId": USER["id"], "authorNickname": USER["nickname"],
                   "content": "![评论图片](/comment-size-test.svg)", "createdAt": THREAD["createdAt"]}],
        "total": 1, "page": 1, "size": 12,
    }))
    page.route("**/comment-size-test.svg", lambda route: route.fulfill(
        content_type="image/svg+xml", body='<svg xmlns="http://www.w3.org/2000/svg" width="1000" height="1600"/>',
    ))
    page.goto(BASE_URL + "/threads/41")
    page.get_by_role("heading", name="评论", exact=True).scroll_into_view_if_needed()
    image = page.locator(".comment-body").get_by_role("img", name="评论图片")
    expect(image).to_be_attached()
    image.evaluate("element => element.decode()")
    expect(image).to_be_visible()
    box = image.bounding_box()
    assert box and 0 < box["height"] <= 225 and abs(box["width"] / box["height"] - 0.625) < .015
    assert page.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")


@pytest.mark.ui
@pytest.mark.parametrize("width", (320, 390, 1440))
def test_message_composer_stays_fixed_and_sends_inserted_emoji(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 850})
    install_fixtures(page)
    peer = {"id": 42, "name": "小林"}
    quota = {"remaining": 10, "limit": 10, "resetAt": "2026-11-27T16:00:00Z"}
    page.route("**/api/v1/chat/direct/42", lambda route: route.fulfill(json={
        "id": None, "peer": peer, "state": "NEW", "friend": True, "mutual": False,
        "canSend": True, "canDecide": False, "blockedByMe": False, "quota": quota,
    }))
    page.route("**/api/v1/chat/conversations?*", lambda route: route.fulfill(json={
        "items": [], "page": 1, "size": 30, "total": 0,
    }))
    message = {"id": 1, "seq": 1, "sender": {"id": USER["id"], "name": "同频用户"},
               "content": "你好👋同频", "createdAt": "2026-11-27T08:00:00Z"}
    sent = []

    def receive(route: Route) -> None:
        sent.append(route.request.post_data_json["content"])
        route.fulfill(status=201, json={"conversationId": 4, "message": message, "state": "ACTIVE", "quota": quota})

    page.route("**/api/v1/chat/direct/42/messages", receive)
    page.goto(BASE_URL + "/messages?peer=42")
    composer = page.get_by_role("textbox", name="消息内容")
    expect(composer).to_be_visible()
    assert composer.evaluate("element => getComputedStyle(element).resize") == "none"
    initial = composer.bounding_box()
    composer.fill("较长的一段文字\n" * 25)
    assert composer.evaluate("element => element.scrollHeight > element.clientHeight")
    after = composer.bounding_box()
    assert initial and after and initial["height"] == after["height"]
    composer.fill("你好同频")
    composer.evaluate("element => element.setSelectionRange(2, 2)")
    trigger = page.get_by_role("button", name="表情", exact=True)
    trigger.click()
    picker = page.get_by_role("group", name="选择表情")
    expect(picker).to_be_in_viewport()
    assert picker.evaluate("element => element.scrollWidth <= element.clientWidth")
    page.keyboard.press("Escape")
    expect(trigger).to_be_focused()
    expect(picker).to_be_hidden()
    trigger.click()
    picker.get_by_role("button", name="挥手", exact=True).click()
    expect(composer).to_have_value(message["content"])
    expect(composer).to_be_focused()
    with page.expect_response("**/api/v1/chat/direct/42/messages"):
        page.get_by_role("button", name="发送", exact=True).click()
    assert sent == [message["content"]]
    if width >= 1280:
        expect(page.locator(".community-artwork__window")).to_be_visible()
        expect(page.locator(".community-artwork__notebook")).to_be_visible()
    assert_header_fits(page, width)

@pytest.mark.ui
@pytest.mark.parametrize("width", (320, 1280))
def test_all_ranking_sections_are_reachable_without_a_scrollbar(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page)
    sections = [{"id": index, "name": f"社区讨论分区 {index}"} for index in range(1, 27)]
    page.route("**/api/v1/sections?*", lambda route: route.fulfill(
        json={"items": sections, "page": 1, "size": 50, "total": len(sections)},
    ))
    page.goto(BASE_URL + "/ranking?sectionId=3")
    filters = page.get_by_test_id("ranking-filters")
    if width >= 1024:
        expect(filters.get_by_role("button", name="社区讨论分区 3", exact=True)).to_have_attribute("aria-pressed", "true")
        filters.get_by_role("button", name="社区讨论分区 26", exact=True).click()
    else:
        select = filters.get_by_role("combobox", name="排行榜分区")
        expect(select).to_have_value("3")
        select.select_option("26")
    expect(page).to_have_url(BASE_URL + "/ranking?page=1&sectionId=26")
    assert filters.evaluate("el => el.scrollWidth <= el.clientWidth + 1")
    assert_header_fits(page, width)


@pytest.mark.ui
@pytest.mark.parametrize("total_tags", (11, 32))
def test_context_tag_pagination_fits_the_narrow_column(page: Page, total_tags: int) -> None:
    page.set_viewport_size({"width": 1024, "height": 560})
    install_fixtures(page)
    page.route("**/api/v1/tags/popular?**", lambda route: route.fulfill(json={
        "items": [{"id": 0, "name": "标签0", "threadCount": 1}],
    }))

    def tags_response(route: Route) -> None:
        query = parse_qs(urlparse(route.request.url).query)
        current = int(query["page"][0])
        start = (current - 1) * 18
        items = [{"id": i, "name": f"标签{i}", "threadCount": 1} for i in range(start, min(start + 18, total_tags))]
        route.fulfill(json={"items": items, "page": current, "size": 18, "total": total_tags})

    page.route("**/api/v1/tags?*", tags_response)
    page.goto(BASE_URL + "/discover")
    heading = page.get_by_role("heading", name="发现", exact=True)
    expect(heading).to_be_visible()
    expect(page.get_by_label("当前筛选")).to_have_count(0)
    page.get_by_role("button", name="更多标签").click()
    expect(page.get_by_text(f"共 {total_tags} 个标签", exact=True)).to_be_visible()
    nav = page.get_by_role("navigation", name="标签分页")
    if total_tags <= 18:
        expect(nav).to_have_count(0)
        return

    previous = nav.get_by_role("button", name="上一页")
    next_page = nav.get_by_role("button", name="下一页")
    expect(previous).to_be_disabled()
    expect(nav.get_by_text("1 / 2", exact=True)).to_be_visible()
    assert nav.evaluate("el => el.scrollWidth <= el.clientWidth + 1")
    for element in (previous, next_page, nav.get_by_text("1 / 2", exact=True)):
        assert element.evaluate("el => getComputedStyle(el).whiteSpace") == "nowrap"
    next_page.click()
    expect(nav.get_by_text("2 / 2", exact=True)).to_be_visible()
    expect(next_page).to_be_disabled()
    expect(previous).to_be_enabled()


@pytest.mark.ui
def test_following_arrows_appear_only_when_the_avatar_row_overflows(page: Page) -> None:
    page.set_viewport_size({"width": 1280, "height": 900})
    page.emulate_media(reduced_motion="reduce")
    install_fixtures(page)
    follows = [{"id": index, "username": f"member{index}", "nickname": f"关注成员{index}"} for index in (902, 903)]
    page.route("**/api/v1/users/901/following?*", lambda route: route.fulfill(
        json={"items": follows, "page": 1, "size": 12, "total": len(follows)},
    ))
    page.route("**/api/v1/threads/following?*", lambda route: route.fulfill(
        json={"items": [THREAD], "page": 1, "size": 10, "total": 1},
    ))
    page.goto(BASE_URL + "/feed")
    expect(page.get_by_role("button", name="关注成员903")).to_be_visible()
    left = page.get_by_role("button", name="向左查看更多关注用户")
    right = page.get_by_role("button", name="向右查看更多关注用户")
    expect(left).to_have_count(0)
    expect(right).to_have_count(0)
    page.set_viewport_size({"width": 320, "height": 900})
    expect(left).to_be_disabled()
    expect(right).to_be_enabled()
    box = right.bounding_box()
    assert box and box["height"] == box["width"]
    right.click()
    expect(left).to_be_enabled()
    expect(right).to_be_disabled()
    page.set_viewport_size({"width": 1280, "height": 900})
    expect(right).to_have_count(0)


@pytest.mark.ui
@pytest.mark.parametrize("width", (320, 390, 1280))
def test_optional_tags_are_entered_through_visible_disclosure(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page)
    page.goto(BASE_URL + "/threads/new", wait_until="networkidle")
    tags = page.get_by_label("标签", exact=True)
    expect(tags).to_be_hidden()
    page.get_by_text("标签（可选）", exact=True).click()
    expect(tags).to_be_visible()
    tags.fill("社区, 阅读")
    expect(tags).to_have_value("社区, 阅读")


@pytest.mark.ui
@pytest.mark.parametrize("width", (320, 390))
def test_mobile_search_escape_restores_trigger(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 844})
    install_fixtures(page)
    page.goto(BASE_URL + "/discover", wait_until="networkidle")
    trigger = page.locator('button[aria-controls="header-search-panel"]')
    trigger.click()
    search = page.get_by_role("textbox", name="搜索关键词")
    expect(search).to_be_focused()
    search.press("Escape")
    expect(search).to_be_hidden()
    expect(trigger).to_be_focused()


@pytest.mark.ui
@pytest.mark.parametrize("width", (320, 390))
def test_editor_link_keyboard_and_route_leave_draft(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 844})
    install_fixtures(page)
    page.goto(BASE_URL + "/threads/new", wait_until="networkidle")
    editor = page.get_by_role("textbox", name="帖子正文", exact=True)
    editor.fill("最后的正文")
    page.get_by_role("button", name="链接", exact=True).click()
    label = page.get_by_placeholder("请输入链接文本")
    expect(label).to_be_focused()
    label.press("Escape")
    expect(label).to_be_hidden()
    expect(editor).to_be_focused()
    page.get_by_role("button", name="链接", exact=True).click()
    label.fill("社区")
    page.get_by_label("链接地址", exact=True).fill("https://example.com/community")
    page.get_by_label("链接地址", exact=True).press("Enter")
    expect(editor).to_have_text("最后的正文[社区](https://example.com/community)")
    expect(editor).to_be_focused()
    page.get_by_role("heading", name="发帖", exact=True).click()
    page.get_by_role("navigation", name="移动端导航").get_by_role("link", name="发现", exact=True).click()
    expect(page).to_have_url(BASE_URL + "/discover")
    saved = page.evaluate("JSON.parse(localStorage.getItem('thread-draft-v1:901'))")
    assert saved["content"] == "最后的正文[社区](https://example.com/community)"


@pytest.mark.ui
@pytest.mark.parametrize("width", (320, 390))
def test_login_dialog_keyboard_focus_and_escape(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 844})
    install_fixtures(page, authenticated=False)
    page.goto(BASE_URL + "/me", wait_until="networkidle")
    trigger = page.get_by_role("button", name="登录", exact=True)
    assert_header_fits(page, width)
    trigger.click()
    dialog = page.get_by_role("dialog")
    expect(dialog).to_be_visible()
    expect(dialog).to_be_focused()
    page.keyboard.press("Shift+Tab")
    assert dialog.evaluate("el => el.contains(document.activeElement)")
    page.keyboard.press("Tab")
    assert dialog.evaluate("el => el.contains(document.activeElement)")
    page.keyboard.press("Escape")
    expect(dialog).to_be_hidden()
    expect(trigger).to_be_focused()



@pytest.mark.ui
@pytest.mark.parametrize("dark", (False, True))
def test_community_artwork_stays_at_the_edges_and_can_be_disabled(page: Page, dark: bool) -> None:
    page.set_viewport_size({"width": 1920, "height": 1080})
    install_fixtures(page, dark=dark)
    page.route("**/api/v1/sections?*", lambda route: route.fulfill(json={
        "items": [
            {"id": 4, "name": "文学阅读", "slug": "literature"},
            {"id": 5, "name": "街头与风光摄影", "slug": "street-landscape"},
            {"id": 6, "name": "地方风味", "slug": "regional-food"},
        ],
        "total": 3, "page": 1, "size": 20,
    }))
    page.goto(BASE_URL + "/discover")
    backdrop = page.locator(".community-artwork")
    artwork = backdrop.locator(".community-artwork__window")
    notebook = backdrop.locator(".community-artwork__notebook")
    showcase = page.get_by_role("navigation", name="分区插画入口")
    cover = showcase.get_by_role("link", name="文学阅读", exact=True)
    expect(backdrop).to_be_visible()
    expect(backdrop).to_have_attribute("aria-hidden", "true")
    expect(backdrop).to_have_css("pointer-events", "none")
    expect(artwork).to_have_css("opacity", "0.22" if dark else "0.53")
    expect(notebook).to_have_css("opacity", "0.22" if dark else "0.4")
    assert "window-paper-plane" in artwork.evaluate(
        "element => getComputedStyle(element).backgroundImage"
    )
    assert "notebook-gingko" in notebook.evaluate("element => getComputedStyle(element).backgroundImage")
    shell = page.locator("#main-content").bounding_box()
    left = artwork.bounding_box()
    right = notebook.bounding_box()
    assert shell and left and right
    assert left["x"] + left["width"] <= shell["x"] + 4
    assert right["x"] >= shell["x"] + shell["width"] - 4
    expect(cover).to_have_attribute("href", "/discover?sectionId=4&page=1")
    expect(showcase.get_by_role("link", name="街头与风光摄影")).to_have_attribute("href", "/discover?sectionId=5&page=1")
    expect(showcase.get_by_role("link", name="地方风味")).to_have_attribute("href", "/discover?sectionId=6&page=1")
    assert len(set(showcase.locator("img").evaluate_all("images => images.map(image => image.getAttribute('src'))"))) == 3

    page.set_viewport_size({"width": 390, "height": 844})
    expect(backdrop).to_be_hidden()
    expect(cover).to_be_visible()

    page.set_viewport_size({"width": 1920, "height": 1080})
    page.goto(BASE_URL + "/my/threads")
    expect(backdrop).to_have_attribute("data-scene", "personal")
    expect(artwork).to_be_visible()
    expect(notebook).to_have_count(0)
    page.goto(BASE_URL + "/settings")
    expect(backdrop).to_have_attribute("data-scene", "personal")
    preference = page.locator("#settings-profile-community-illustrations")
    expect(preference).to_be_checked()
    preference.uncheck()

    page.goto(BASE_URL + "/discover")
    expect(backdrop).to_have_count(0)
    expect(cover).to_be_visible()



@pytest.mark.ui
@pytest.mark.parametrize("width", (390, 1920))
def test_article_aligns_title_summary_and_prose_without_duplicate_guest_copy(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page, authenticated=False)
    page.route("**/api/v1/threads/41", lambda route: route.fulfill(json={
        **THREAD, "title": "一起分享近期的阅读心得",
        "content": "先分享几条观察。\n\n## 阅读要点\n\n讨论从这里开始。\n\n## 我的观察\n\n按需记录。\n\n## 接下来\n\n欢迎交流。",
    }))
    page.route("**/api/v1/ai/summary/41", lambda route: route.fulfill(status=401, json={"message": "Unauthorized"}))
    page.goto(BASE_URL + "/threads/41")
    article = page.locator(".thread-detail-article")
    expect(article.get_by_text("登录后可以查看和生成 AI 摘要。", exact=True)).to_have_count(1)
    title = article.locator("h1").bounding_box()
    summary = article.get_by_text("AI 摘要", exact=True).bounding_box()
    prose = article.get_by_text("先分享几条观察。", exact=True).bounding_box()
    outline = article.get_by_role("navigation", name="文章目录")
    expect(outline.get_by_role("link", name="阅读要点")).to_have_attribute("href", "#thread-heading-1")
    assert title and summary and prose
    assert abs(title["x"] - summary["x"]) <= 1
    assert abs(title["x"] - prose["x"]) <= 1
    assert prose["y"] < 420
    if width >= 1920:
        article_box = article.bounding_box()
        prose_column = article.locator(".thread-content-main").bounding_box()
        outline_box = outline.bounding_box()
        assert article_box and article_box["width"] >= 1280
        assert prose_column and prose_column["width"] >= 1000
        assert outline_box and prose_column["x"] + prose_column["width"] <= outline_box["x"]
        expect(page.locator(".community-artwork")).to_have_attribute("data-scene", "reading")
    assert_header_fits(page, width)


@pytest.mark.ui
@pytest.mark.parametrize("width", (390, 1920))
def test_missing_page_offers_a_discover_link(page: Page, width: int) -> None:
    page.set_viewport_size({"width": width, "height": 900})
    install_fixtures(page, authenticated=False)
    page.goto(BASE_URL + "/preview/missing-page")
    main = page.get_by_role("main")
    expect(main.get_by_role("heading", name="页面找不到了", exact=True)).to_be_visible()
    expect(main.locator('[data-illustration="not-found"]')).to_be_visible()
    main.get_by_role("link", name="返回发现", exact=True).click()
    expect(page).to_have_url(BASE_URL + "/discover")
    expect(main.get_by_role("heading", name="发现", exact=True)).to_be_visible()
