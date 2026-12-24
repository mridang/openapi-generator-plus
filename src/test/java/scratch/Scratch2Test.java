package scratch;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class Scratch2Test {
    @Test
    void probe() throws Exception {
        String s = Files.readString(Path.of("/tmp/p833/in.yaml"));
        var po = new io.swagger.v3.parser.core.models.ParseOptions(); po.setResolve(true); po.setResolveFully(false); po.setFlatten(true); OpenAPI api = new OpenAPIV3Parser().readContents(s, null, po).getOpenAPI();
        var item = api.getPaths().get("/p");
        String b = "itemParams=" + item.getParameters()==null?null:item.getParameters().size() + "\nopParams=" + item.getGet().getParameters().stream().map(x -> x.getName()+"/"+x.getIn()+"/"+x.get$ref()+"/"+x.getSchema()).toList();
        Files.writeString(Path.of("/tmp/p833/s2.txt"), b.toString());
    }
}
