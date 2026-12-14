pipeline {
    agent { label 'server4you-vps' }

    environment {
        GIT_REPO           = 'https://github.com/jhromeroabx/web_api_minio.git'
        GIT_BRANCH         = 'main'        
        LOCAL_REPO_PATH    = "/home/jhosep-epc/Documentos/PROYECTOS/web_api_minio"
        COMPOSE_PROJECT_NAME = 'web-api-minio'
        PROJECT_FILE = 'web_api_users.csproj'
        REGISTRY_IMAGE = 'ghcr.io/jhromeroabx/web_api_minio'
        ENV_BACKUP_PATH   = '/opt/jenkins/envs/prod/.env_backup_web_api_minio_prod'
        ASPNETCORE_ENVIRONMENT = 'Production'
        ENVIRONMENT = 'production'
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
                            sh '''
                                set -eu
                                GIT_REPO_WITHOUT_SCHEME=$(printf '%s' "$GIT_REPO" | sed 's#^https://##')
                                git clone -b "$GIT_BRANCH" \
                                    "https://$GIT_USERNAME:$GIT_PASSWORD@$GIT_REPO_WITHOUT_SCHEME" \
                                    "$LOCAL_REPO_PATH"
                            '''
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
                            echo "🔧 Restaurando variables de producción..."
                            test -s "$ENV_BACKUP_PATH"
                            cp "$ENV_BACKUP_PATH" .env
                            chmod 600 .env
                            echo "✅ Archivo .env restaurado"
                        '''
                    }
                }
            }
        }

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

                            export DOTNET_NOLOGO=true

                            test -f "$PROJECT_FILE"
                            IMAGE_VERSION=$(dotnet msbuild "$PROJECT_FILE" -nologo -getProperty:Version |
                                grep -Eo '^[0-9]+[.][0-9]+[.][0-9]+([.-][0-9A-Za-z.-]+)?$' |
                                tail -n 1)
                            test -n "$IMAGE_VERSION"
                            IMAGE_TAG="$IMAGE_VERSION-prod"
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
                            echo "✅ Despliegue de PRODUCCIÓN completado"
                        '''
                    }
                }
            }
        }
    }

    post {
        always {
            cleanWs()
        }
        success {
            echo '✅ Pipeline de PRODUCCIÓN exitoso'
        }
        failure {
            echo '❌ Pipeline de PRODUCCIÓN falló'
        }
    }
}
