package utils;

import org.yaml.snakeyaml.Yaml;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class ConnectConfig {

    private final String host;
    private final String port;
    private final String user;
    private final String password;
    private final String db;
    private final DatabaseType type;

    public ConnectConfig() throws FileNotFoundException, NullPointerException, ClassNotFoundException {
        InputStream input = ConnectConfig.class.getClassLoader().getResourceAsStream("application_template.yaml");
        if (input == null) {
            throw new FileNotFoundException("Cannot find application_template.yaml in classpath");
        }
        BufferedReader br = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        Yaml yaml = new Yaml();
        Map<String, Object> objectMap = yaml.load(br);
        /* initialize all configures */
        host = (String)objectMap.getOrDefault("host", "localhost");
        port = (String)objectMap.getOrDefault("port", "3306");
        user = (String)objectMap.getOrDefault("user", "root");
        password = (String)objectMap.getOrDefault("password", "");
        db = (String)objectMap.getOrDefault("db", "library");
        type = DatabaseType.instance((String)objectMap.getOrDefault("type", "mysql"));
        /* load database connect driver */
        Class.forName(type.getDriverName());
    }

    @Override
    public String toString() {
        return "utils.ConnectConfig: {" + "host='" + host + '\'' +
                ", port='" + port + '\'' +
                ", user='" + user + '\'' +
                ", password='" + password + '\'' +
                ", db='" + db + '\'' +
                ", type='" + type.toString() + '\'' +
                '}';
    }

    public String getHost() {
        return host;
    }

    public String getPort() {
        return port;
    }

    public String getUser() {
        return user;
    }

    public String getPassword() {
        return password;
    }

    public String getDB() {
        return db;
    }

    public DatabaseType getType() {
        return type;
    }
}
