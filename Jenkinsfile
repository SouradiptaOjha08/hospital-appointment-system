// Hospital Appointment System: one commit -> tests -> coverage -> SonarQube -> images -> Trivy -> dev
// -> smoke test -> manual approval -> prod; automatic rollback of the environment that failed.
// Secrets are referenced only by credential ID (jenkins/casc.yaml, Manage Jenkins > Credentials).

// No `def`: a script-level binding, so the helper methods at the bottom can see it.
SERVICES = ['api-gateway', 'auth-service', 'patient-service', 'doctor-service', 'appointment-service']

pipeline {
    agent any

    options {
        timestamps()
        timeout(time: 90, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '15'))
        disableConcurrentBuilds()          // two builds must never deploy at the same time
    }

    triggers {
        pollSCM('H/5 * * * *')             // or a GitHub webhook to http://<jenkins>/github-webhook/ (docs/09)
    }

    parameters {
        booleanParam(name: 'RUN_SONAR', defaultValue: false,
                description: 'SonarQube analysis + quality gate (start SonarQube first: ~2 GB RAM)')
        booleanParam(name: 'LOCAL_ONLY', defaultValue: true,
                description: 'Copy images into Kind (kind load) instead of pushing them to Docker Hub')
        string(name: 'DOCKERHUB_NAMESPACE', defaultValue: '',
                description: 'Docker Hub user/organisation for LOCAL_ONLY=false (credential ID: dockerhub)')
    }

    environment {
        KIND_CLUSTER = 'kind-cluster'
        // The NGINX Ingress as seen from the Jenkins container, which is attached to the "kind" Docker network.
        INGRESS_URL = 'http://kind-cluster-control-plane'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.GIT_SHORT = sh(script: 'git rev-parse --short=7 HEAD', returnStdout: true).trim()
                    env.IMAGE_TAG = "${env.GIT_SHORT}-${env.BUILD_NUMBER}"     // never only "latest"
                    if (!params.LOCAL_ONLY && !params.DOCKERHUB_NAMESPACE?.trim()) {
                        error 'DOCKERHUB_NAMESPACE is required when LOCAL_ONLY is false'
                    }
                    currentBuild.description = "images ${env.IMAGE_TAG}"
                }
            }
        }

        stage('Build & Unit Test') {
            steps {
                // Unit + integration tests, and JaCoCo's 80 % line check per module (parent pom).
                sh './mvnw -B -ntp clean verify'
            }
            post {
                always {
                    junit testResults: '**/target/surefire-reports/TEST-*.xml', allowEmptyResults: false
                }
            }
        }

        stage('Code Coverage') {
            steps {
                recordCoverage(
                        tools: [[parser: 'JACOCO', pattern: '**/target/site/jacoco/jacoco.xml']],
                        id: 'jacoco', name: 'JaCoCo coverage', sourceCodeRetention: 'EVERY_BUILD',
                        sourceDirectories: SERVICES.collect { svc -> [path: "${svc}/src/main/java"] },
                        qualityGates: [[threshold: 80.0, metric: 'LINE', baseline: 'PROJECT', criticality: 'FAILURE']])
                script {
                    // The quality gate only marks the build; stop here instead of building images.
                    if (currentBuild.resultIsWorseOrEqualTo('FAILURE')) {
                        error 'Line coverage of the whole project is below 80 %'
                    }
                }
            }
        }

        stage('SonarQube Analysis') {
            when { expression { params.RUN_SONAR } }
            steps {
                withSonarQubeEnv('sonarqube') {
                    // Reuses the compiled classes and JaCoCo XML from the build stage.
                    sh './mvnw -B -ntp org.sonarsource.scanner.maven:sonar-maven-plugin:sonar'
                }
            }
        }

        stage('Quality Gate') {
            when { expression { params.RUN_SONAR } }
            steps {
                // SonarQube calls back http://jenkins:8080/sonarqube-webhook/ when its background task is done.
                timeout(time: 10, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Docker Build') {
            steps {
                script {
                    parallel SERVICES.collectEntries { svc ->
                        [(svc): { sh "docker build -f ${svc}/Dockerfile -t ${imageRef(svc)} ." }]
                    }
                }
            }
        }

        stage('Trivy Scan') {
            steps {
                script {
                    // Scan all five, then fail once with the list (one report per image is archived).
                    def vulnerable = []
                    SERVICES.each { svc ->
                        int rc = sh(returnStatus: true, script: """
                            trivy image --scanners vuln --severity CRITICAL --ignore-unfixed --exit-code 1 \
                              --no-progress --timeout 15m --format table --output trivy-${svc}.txt ${imageRef(svc)}
                        """)
                        if (rc == 1) {
                            vulnerable << svc
                            sh "cat trivy-${svc}.txt"
                        } else if (rc != 0) {
                            error "Trivy could not scan ${svc} (exit code ${rc})"
                        }
                    }
                    if (vulnerable) {
                        error "CRITICAL vulnerabilities with a fix available in: ${vulnerable.join(', ')}"
                    }
                }
            }
        }

        stage('Push Images') {
            steps {
                script {
                    if (params.LOCAL_ONLY) {
                        SERVICES.each { svc -> sh "kind load docker-image ${imageRef(svc)} --name ${env.KIND_CLUSTER}" }
                    } else {
                        withCredentials([usernamePassword(credentialsId: 'dockerhub',
                                usernameVariable: 'DOCKERHUB_USER', passwordVariable: 'DOCKERHUB_TOKEN')]) {
                            // Throw-away Docker config: the login never lands in the Jenkins home directory.
                            sh '''
                                export DOCKER_CONFIG="$(mktemp -d)"
                                trap 'rm -rf "$DOCKER_CONFIG"' EXIT
                                echo "$DOCKERHUB_TOKEN" | docker login -u "$DOCKERHUB_USER" --password-stdin
                            ''' + SERVICES.collect { svc -> "docker push ${imageRef(svc)}" }.join('\n')
                        }
                    }
                }
            }
        }

        stage('Deploy to Dev') {
            steps {
                script { deploy('dev') }
            }
        }

        stage('Smoke Test') {
            steps {
                sh "./scripts/smoke-test.sh ${env.INGRESS_URL} dev.hospital.local"
            }
        }

        stage('Approve Prod') {
            steps {
                timeout(time: 30, unit: 'MINUTES') {
                    input message: "Deploy ${env.IMAGE_TAG} to hospital-prod?", ok: 'Deploy to prod'
                }
            }
        }

        stage('Deploy to Prod') {
            steps {
                script {
                    deploy('prod')
                    // prod has no demo data, so only check that the gateway answers through the Ingress.
                    sh """
                        curl -fsS --retry 20 --retry-delay 3 --retry-all-errors -H 'Host: hospital.local' \
                          ${env.INGRESS_URL}/actuator/health/readiness
                    """
                }
            }
        }
    }

    post {
        failure {
            script {
                // DEPLOYING_TO is set when a deploy starts: roll back only the environment that was touched.
                if (env.DEPLOYING_TO) {
                    rollback(env.DEPLOYING_TO)
                }
            }
        }
        always {
            archiveArtifacts artifacts: 'trivy-*.txt', allowEmptyArchive: true
        }
        cleanup {
            cleanWs()          // `cleanup` runs after every other post block, so rollback still had the workspace
        }
    }
}

/** Image name for this build: local images for Kind, or <namespace>/hospital-<service> on Docker Hub. */
String imageRef(String svc) {
    String repo = params.LOCAL_ONLY ? "hospital/${svc}" : "${params.DOCKERHUB_NAMESPACE.trim()}/hospital-${svc}"
    return "${repo}:${env.IMAGE_TAG}"
}

/** kustomize edit set image + kubectl apply -k, then wait for every rollout (as the jenkins-deployer account). */
void deploy(String envName) {
    env.DEPLOYING_TO = envName
    withCredentials([file(credentialsId: 'kubeconfig-deployer', variable: 'KUBECONFIG')]) {
        dir("k8s/overlays/${envName}") {
            // Changes only this build's workspace copy of the overlay; Git keeps the ":local" placeholder.
            sh SERVICES.collect { svc -> "kustomize edit set image hospital/${svc}=${imageRef(svc)}" }.join('\n')
        }
        String k = "kubectl --context hospital-${envName}"
        sh "${k} apply -k k8s/overlays/${envName}"
        // appointment-service has no replicas field (the HPA owns it) and an HPA does nothing at 0 replicas,
        // so an environment that was scaled to 0 would stay down: give it one pod back.
        sh "[ \"\$(${k} get deployment appointment-service -o jsonpath='{.spec.replicas}')\" != 0 ] || ${k} scale deployment/appointment-service --replicas=1"
        sh "${k} rollout status statefulset/mysql --timeout=300s"
        SERVICES.each { svc -> sh "${k} rollout status deployment/${svc} --timeout=300s" }
    }
}

/** Back to the previous ReplicaSet of every service, then wait until that version is running again. */
void rollback(String envName) {
    echo "Rolling back hospital-${envName}"
    withCredentials([file(credentialsId: 'kubeconfig-deployer', variable: 'KUBECONFIG')]) {
        String k = "kubectl --context hospital-${envName}"
        SERVICES.each { svc ->
            // The very first deployment has no previous revision; nothing to undo then.
            int rc = sh(returnStatus: true, script: "${k} rollout undo deployment/${svc}")
            if (rc == 0) {
                sh(returnStatus: true, script: "${k} rollout status deployment/${svc} --timeout=300s")
            }
        }
    }
}
