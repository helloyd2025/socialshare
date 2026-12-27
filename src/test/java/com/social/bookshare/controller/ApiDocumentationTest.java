package com.social.bookshare.controller;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import com.social.bookshare.controller.error.ApiErrors;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.*;

class ApiDocumentationTest {
    @Test void ciWorkflowParsesAndRunsBothTestSuitesWithReadOnlyRepositoryPermissions() throws Exception {
        Map<?,?> config=new org.yaml.snakeyaml.Yaml().load(Files.readString(Path.of(".github/workflows/ci.yml")));
        Object triggers=config.containsKey("on")?config.get("on"):config.get(Boolean.TRUE);
        assertThat(((Map<?,?>)triggers).keySet().stream().map(Object::toString).toList()).contains("push","pull_request","workflow_dispatch");
        assertThat(config.get("permissions")).isEqualTo(Map.of("contents","read"));
        var jobs=(Map<?,?>)config.get("jobs"); var job=(Map<?,?>)jobs.get("verify");
        String steps=job.get("steps").toString();
        assertThat(steps).contains("java-version=25","test build integrationTest","docker info","always()","build/test-results/");
        assertThat(steps).doesNotContain("pull_request_target","git push");
    }
    @Test void openApiCoversEveryControllerRouteAndResolvesLocalReferences() throws Exception {
        var root=new ObjectMapper().readTree(Files.readString(Path.of("docs/api/openapi.json")));
        assertThat(root.path("openapi").asText()).isEqualTo("3.1.0");
        Set<String> documented=new TreeSet<>(), actual=new TreeSet<>(), operationIds=new HashSet<>();
        root.path("paths").fields().forEachRemaining(path -> path.getValue().fields().forEachRemaining(method -> {
            documented.add(method.getKey().toUpperCase(Locale.ROOT)+" "+path.getKey());
            assertThat(operationIds.add(method.getValue().path("operationId").asText())).isTrue();
            for(String name:path.getKey().split("[{}]")) {
                if(!path.getKey().contains("{"+name+"}")) continue;
                assertThat(method.getValue().path("parameters")).anyMatch(p -> p.path("name").asText().equals(name) && p.path("in").asText().equals("path") && p.path("required").asBoolean());
            }
        }));
        var scanner=new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        for(var definition:scanner.findCandidateComponents("com.social.bookshare.controller.api")) {
            var type=Class.forName(definition.getBeanClassName());
            var prefix=AnnotatedElementUtils.findMergedAnnotation(type,RequestMapping.class);
            for(var method:type.getDeclaredMethods()) {
                var mapping=AnnotatedElementUtils.findMergedAnnotation(method,RequestMapping.class);
                if(mapping==null) continue;
                String base=prefix==null || prefix.path().length==0?"":prefix.path()[0];
                String leaf=mapping.path().length==0?"":mapping.path()[0];
                for(var verb:mapping.method()) actual.add(verb.name()+" "+base+leaf);
            }
        }
        assertThat(documented).containsExactlyElementsOf(actual);
        validateRefs(root,root);
        Set<String> fields=new HashSet<>(); root.at("/components/schemas/ApiError/properties").fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder(Arrays.stream(ApiErrors.Body.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName).toArray(String[]::new));
    }
    private void validateRefs(JsonNode node,JsonNode root) {
        if(node.has("$ref")) {
            String ref=node.path("$ref").asText(); assertThat(ref).startsWith("#/"); assertThat(root.at(ref.substring(1)).isMissingNode()).isFalse();
        }
        node.elements().forEachRemaining(child -> validateRefs(child,root));
    }
}
