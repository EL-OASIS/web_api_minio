pipeline {
    agent { label 'docker-agent' }

    environment {
        GIT_REPO           = 'https://github.com/jhromeroabx/web_api_minio.git'
        GIT_BRANCH         = 'develope'
        LOCAL_REPO_PATH    = "/home/diego-epc/Documentos/PROYECTOS/web_api_minio"
        COMPOSE_PROJECT_NAME = 'web-api-minio'
        PROJECT_FILE = 'web_api_users.csproj'
        REGISTRY_IMAGE = 'ghcr.io/jhromeroabx/web_api_minio'
        ENV_BACKUP_PATH   = '/opt/jenkins/envs/dev/.env_backup_web_api_minio_dev'
        ASPNETCORE_ENVIRONMENT = 'Development'
        ENVIRONMENT = 'development'
    }

    stages {
        stage('Verificar/Clonar repositorio') {
            steps {
                script {
                    sh '''
                        set -eu
                        test -s "$ENV_BACKUP_PATH"
                    '''

                    if (!fileExists("${env.LOCAL_REPO_PATH}/.git")) {
                        echo '📁 Directorio no existe. Clonando repositorio...'
                        withCredentials([
                            usernamePassword(
                                credentialsId: 'github-token',
                                usernameVariable: 'GIT_USERNAME',
                                passwordVariable: 'GIT_PASSWORD'
                            )
                        ]) {
                            sh """
                                set -eu
                                git clone -b ${env.GIT_BRANCH} https://\$GIT_USERNAME:\$GIT_PASSWORD@${env.GIT_REPO.replace('https://','')} ${env.LOCAL_REPO_PATH}
                            """
                        }
                    } else {
                        echo '📁 Directorio existente. Actualizando repositorio...'
                        dir("${env.LOCAL_REPO_PATH}") {
                            withCredentials([
                                usernamePassword(
                                    credentialsId: 'github-token',
                                    usernameVariable: 'GIT_USERNAME',
                                    passwordVariable: 'GIT_PASSWORD'
                                )
                            ]) {
                                sh '''
                                    set -eu

                                    GIT_REPO_WITHOUT_SCHEME=$(printf '%s' "$GIT_REPO" | sed 's#^https://##')
                                    git remote set-url origin \
                                        "https://$GIT_USERNAME:$GIT_PASSWORD@$GIT_REPO_WITHOUT_SCHEME"
                                    git fetch origin "$GIT_BRANCH"
                                    git remote set-url origin "$GIT_REPO"
                                    git checkout -B "$GIT_BRANCH" "origin/$GIT_BRANCH"
                                '''
                            }
                        }
                    }

                    dir("${env.LOCAL_REPO_PATH}") {
                        sh '''
                            set -eu
                            echo "🔧 Restaurando variables de desarrollo..."
                            test -s "$ENV_BACKUP_PATH"
                            cp "$ENV_BACKUP_PATH" .env
                            chmod 600 .env
                            echo "✅ Archivo .env restaurado"
                        '''
                    }
                }
            }
        }

        // stage SonarQube comentado
        // stage('Análisis SonarQube') {
        //     steps {
        //         withSonarQubeEnv('SonarQube Loasi') {
        //             dir("${env.LOCAL_REPO_PATH}") {
        //                                     sh '''
        //                                             set -e

        //                                             export DOTNET_TOOLS_DIR="$HOME/.dotnet/tools"
        //                                             export PATH="$PATH:$DOTNET_TOOLS_DIR"

        //                                             echo "🧹 Limpiando artefactos previos de pruebas y cobertura"
        //                                             rm -rf tests/web_api_users.Tests/TestResults

        //                                             echo "🔧 Instalando/actualizando dotnet-sonarscanner"
        //                                             ORIGINAL_DIR="$PWD"
        //                                             cd "$HOME"
        //                                             dotnet tool update dotnet-sonarscanner --tool-path "$DOTNET_TOOLS_DIR" || \
        //                                             dotnet tool install dotnet-sonarscanner --tool-path "$DOTNET_TOOLS_DIR"
        //                                             cd "$ORIGINAL_DIR"

        //                                             echo "📦 Restaurando dependencias .NET"
        //                                             dotnet restore web_api_users.sln

        //                                             SONAR_PROPS_BACKUP=""
        //                                             trap 'if [ -n "$SONAR_PROPS_BACKUP" ] && [ -f "$SONAR_PROPS_BACKUP" ]; then mv "$SONAR_PROPS_BACKUP" sonar-project.properties; fi' EXIT
        //                                             if [ -f sonar-project.properties ]; then
        //                                                 echo "📄 Desactivando temporalmente sonar-project.properties para SonarScanner for .NET"
        //                                                 SONAR_PROPS_BACKUP="sonar-project.properties.jenkins.bak"
        //                                                 mv sonar-project.properties "$SONAR_PROPS_BACKUP"
        //                                             fi

        //                                             echo "🚀 Iniciando análisis SonarQube"
        //                                             dotnet-sonarscanner begin \
        //                                                 /k:"${SONAR_PROJECT_KEY}" \
        //                                                 /d:sonar.host.url="$SONAR_HOST_URL" \
        //                                                 /d:sonar.token="$SONAR_AUTH_TOKEN" \
        //                                                 /d:sonar.exclusions="**/bin/**,**/obj/**" \
        //                                                 /d:sonar.coverage.exclusions="**/Properties/Resources.Designer.cs" \
        //                                                 /d:sonar.cs.opencover.reportsPaths="tests/web_api_users.Tests/TestResults/Coverage/coverage.opencover.xml" \
        //                                                 /d:sonar.cs.vstest.reportsPaths="tests/web_api_users.Tests/TestResults/*.trx"

        //                                             echo "🏗️ Compilando solución"
        //                                             dotnet build web_api_users.sln --no-restore

        //                                             echo "🧪 Ejecutando pruebas con cobertura OpenCover"
        //                                             dotnet test tests/web_api_users.Tests/web_api_users.Tests.csproj \
        //                                                 --no-build \
        //                                                 --logger "trx" \
        //                                                 --results-directory tests/web_api_users.Tests/TestResults \
        //                                                 /p:CollectCoverage=true

        //                                             test -s tests/web_api_users.Tests/TestResults/Coverage/coverage.opencover.xml

        //                                             echo "✅ Cerrando análisis SonarQube"
        //                                             dotnet-sonarscanner end /d:sonar.token="$SONAR_AUTH_TOKEN"

        //                                             if [ -n "$SONAR_PROPS_BACKUP" ] && [ -f "$SONAR_PROPS_BACKUP" ]; then
        //                                                 mv "$SONAR_PROPS_BACKUP" sonar-project.properties
        //                                             fi
        //                                     '''
        //             }
        //         }
        //     }
        // }
        
        stage('Cleanup Docker Proyecto') {
            steps {
                dir("${env.LOCAL_REPO_PATH}") {
                    sh '''
                        set -eu
                        echo "🧹 Validando la configuración de Docker Compose..."
                        docker compose -p "$COMPOSE_PROJECT_NAME" config --quiet
                        echo "✅ Configuración de Docker Compose válida"
                    '''
                }
            }
        }

        stage('Levantar App con Docker Compose') {
            steps {
                dir("${env.LOCAL_REPO_PATH}") {
                    withCredentials([
                        usernamePassword(
                            credentialsId: 'github-token',
                            usernameVariable: 'GIT_USERNAME',
                            passwordVariable: 'GIT_PASSWORD'
                        )
                    ]) {
                        sh '''
                            set -eu
                            trap 'docker logout ghcr.io >/dev/null 2>&1 || true' EXIT

                            test -f "$PROJECT_FILE"
                            IMAGE_VERSION=$(dotnet msbuild "$PROJECT_FILE" -getProperty:Version)
                            test -n "$IMAGE_VERSION"
                            IMAGE_TAG="$IMAGE_VERSION-dev"
                            export IMAGE_TAG

                            echo "📦 Versión a desplegar: $IMAGE_TAG"
                            echo "🌍 Ambiente: $ENVIRONMENT"

                            echo "🔐 Iniciando sesión en GHCR..."
                            printf '%s' "$GIT_PASSWORD" |
                                docker login ghcr.io -u "$GIT_USERNAME" --password-stdin

                            echo "⬇️ Descargando imagen publicada..."
                            if ! docker compose -p "$COMPOSE_PROJECT_NAME" pull; then
                                echo "❌ No se pudo descargar la imagen con tag $IMAGE_TAG."
                                exit 1
                            fi

                            echo "🚀 Levantando contenedor actualizado..."
                            docker compose -p "$COMPOSE_PROJECT_NAME" up -d --no-build --remove-orphans

                            echo "📋 Estado de los contenedores:"
                            docker compose -p "$COMPOSE_PROJECT_NAME" ps
                            echo "✅ Despliegue de DESARROLLO completado"
                        '''
                    }
                }
            }
        }
    }
}
