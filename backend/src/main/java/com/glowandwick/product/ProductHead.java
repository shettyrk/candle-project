package com.glowandwick.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

@RestController
public class ProductHead {
    private final Catalog catalog;
    private final ObjectMapper json;
    private final URI origin;

    public ProductHead(Catalog catalog, ObjectMapper json, @Value("${STORE_URL:http://localhost:8080}") String origin) {
        this.catalog = catalog;
        this.json = json;
        this.origin = URI.create(origin);
    }

    @GetMapping(value = "/api/v1/product-head/{slug}", produces = "text/html;charset=UTF-8")
    String head(@PathVariable String slug) throws JsonProcessingException {
        var product = catalog.one(slug);
        String name = product.get("name").toString();
        String customTitle = Objects.toString(product.get("seoTitle"), "");
        String title = (customTitle.isBlank() ? name : customTitle) + " | Glow & Wick";
        String description = Objects.toString(product.get("seoDescription"), "");
        if (description.isBlank()) description = product.get("description").toString();
        String url = origin.resolve("/products/" + product.get("slug")).toString();
        String image = origin.resolve(product.get("image").toString()).toString();
        String availability = ((Number) product.get("stock")).intValue() > 0 ? "InStock" : "OutOfStock";
        String structured = json.writeValueAsString(Map.of(
                        "@context",
                        "https://schema.org",
                        "@type",
                        "Product",
                        "name",
                        name,
                        "description",
                        description,
                        "image",
                        image,
                        "url",
                        url,
                        "offers",
                        Map.of(
                                "@type",
                                "Offer",
                                "price",
                                product.get("price"),
                                "priceCurrency",
                                "INR",
                                "url",
                                url,
                                "availability",
                                "https://schema.org/" + availability)))
                .replace("<", "\\u003c");
        return """
                <title>%s</title>
                <meta name="description" content="%s">
                <meta property="og:title" content="%s">
                <meta property="og:description" content="%s">
                <meta property="og:type" content="product">
                <meta property="og:url" content="%s">
                <meta property="og:image" content="%s">
                <link rel="canonical" href="%s">
                <script type="application/ld+json" id="product-schema">%s</script>
                """
                .formatted(
                        escape(title),
                        escape(description),
                        escape(title),
                        escape(description),
                        escape(url),
                        escape(image),
                        escape(url),
                        structured);
    }

    private String escape(String value) {
        return HtmlUtils.htmlEscape(value);
    }
}
