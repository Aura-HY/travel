package com.aitravel.backend.note;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** 本地图片存储：发布笔记图片经后端上传并保存到本地目录；后续可替换为对象存储。 */
@Service
public class LocalImageStorage {

	public static final long MAX_BYTES = 5L * 1024 * 1024;
	private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

	private final Path root;

	@Autowired
	public LocalImageStorage(@Value("${app.upload.dir:data/uploads}") String directory) {
		this(Paths.get(directory));
	}

	public LocalImageStorage(Path root) {
		this.root = root.toAbsolutePath().normalize();
	}

	public String store(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("请选择要上传的图片");
		}
		if (file.getSize() > MAX_BYTES) {
			throw new IllegalArgumentException("图片大小不能超过 5MB");
		}
		String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
		if (!ALLOWED_TYPES.contains(contentType)) {
			throw new IllegalArgumentException("仅支持 JPG、PNG 或 WebP 图片");
		}
		String extension = switch (contentType) {
			case "image/png" -> ".png";
			case "image/webp" -> ".webp";
			default -> ".jpg";
		};
		String filename = UUID.randomUUID() + extension;
		try {
			Files.createDirectories(root);
			Path target = path(filename);
			if (target == null) {
				throw new IllegalArgumentException("图片文件名不正确");
			}
			try (var input = file.getInputStream()) {
				Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
			}
			return "/api/uploads/" + filename;
		}
		catch (IOException exception) {
			throw new IllegalStateException("图片保存失败，请重试");
		}
	}

	public String storePrivate(MultipartFile file, UUID authUid) {
		LocalImageStorage privateStorage = new LocalImageStorage(root.resolve("private").resolve(authUid.toString()));
		String name = privateStorage.store(file).substring("/api/uploads/".length());
		return "/api/journal/images/" + name;
	}

	public Path privatePath(UUID authUid, String filename) {
		return new LocalImageStorage(root.resolve("private").resolve(authUid.toString())).path(filename);
	}

	public boolean existsPrivateUrl(String url, UUID authUid) {
		if (url == null || !url.startsWith("/api/journal/images/")) return false;
		Path target = privatePath(authUid, url.substring("/api/journal/images/".length()));
		return target != null && Files.isRegularFile(target);
	}

	public boolean existsUrl(String url) {
		if (url == null || !url.startsWith("/api/uploads/")) {
			return false;
		}
		Path target = path(url.substring("/api/uploads/".length()));
		return target != null && Files.isRegularFile(target);
	}

	public Path path(String filename) {
		if (filename == null || !filename.matches("[A-Za-z0-9._-]+") || filename.endsWith(".")) {
			return null;
		}
		Path target = root.resolve(filename).normalize();
		return target.startsWith(root) ? target : null;
	}

	public String contentType(Path file) {
		try {
			String probed = Files.probeContentType(file);
			if (probed != null) {
				return probed;
			}
		}
		catch (IOException ignored) {
			// 使用扩展名兜底。
		}
		String name = file.getFileName().toString().toLowerCase();
		if (name.endsWith(".png")) {
			return "image/png";
		}
		if (name.endsWith(".webp")) {
			return "image/webp";
		}
		return "image/jpeg";
	}
}
