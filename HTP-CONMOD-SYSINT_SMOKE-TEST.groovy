// "Main" Jenkinsfile
// = stages of Pipeline HTP-CONMOD-SYSINT-SMOKE-TEST
// !!! Make sure that these two are the same:
//     The "Jenkinsfile" on the integration test github repo
//         https://github-ix.int.automotive-wan.com/vni-ConMod/sw.conmod.integration.tests
//     and the config of the pipeline
//         https://buic-jenkins-dpk-1.contiwan.com/job/Conmod/job/HTP-CONMOD-SYSINT-SMOKE-TEST/ TODO: Mustang replacement!
//
def BASELINE_VERSION
def parsing_rule = 'integration_tests/utils/jenkins_parsing_rules'
def STAGE_TIMEOUT_MIN = 120
def MINUTES = 'MINUTES'

pipeline {
    agent {
        label 'conmod_smoke_windows'
    }
    options {
        ansiColor('xterm')
    }
    stages {
        stage('Cleanup last run') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                deleteDir()
            }
        }
        stage('Clone GitHub Repo - sw.conmod.integration.tests') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                //git branch: 'master',
                git branch: params.branch,
                credentialsId: '4673401a-71c9-42ee-90e2-5a8fc1e0409b',
                url: 'git@github-ix.int.automotive-wan.com:vni-ConMod/sw.conmod.integration.tests.git'
            }
        }
        stage('Add informations to Jenkins') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                script {
                    if (params.release_label != '-') {
                        // use the release version given as parameter
                        BASELINE_VERSION = params.release_label
                    } else {
                        // fetch from online release plan
                        BASELINE_VERSION = powershell(
                            script: "python -c 'from integration_tests.utils.read_release_plan \
import read_release_plan; read_release_plan()'",
                            returnStdout: true
                        ).split('Release label: ')[1]
                    }
                    // build description is the version plus test type:
                    currentBuild.description = "${BASELINE_VERSION}_${params.type}"
                }
            }
        }
        stage('pull swl-bundle from artifactory') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                powershell(script: """
                python ./interact_with_artifactory.py --type ${type} --user uidg4627 \
--token ${artifactory_token} --pull_or_push pull --int_release ${int_release} \
--release_label ${BASELINE_VERSION} --swl_bundle '${SWL_BUNDLE}'
                """
                )
            }
        }
        stage('run integration tests') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                script {
                    //if (env.int_release == 'conmod-sa515m-ipa-3.y') {
                    //    error 'actually the int_rleases with =>
                    //           <conmod-sa515m-ipa-3.y> are not allowed for tests'
                    //} else {
                        // The BASELINE_VERSION will be used from the defined variable,
                        // which is set in stage => "Add informations to Jenkins"
                        powershell(script: """
                            python ./main_integration.py --type ${type} --int_release ${int_release} \
--release_label ${BASELINE_VERSION}
                        """
                        )
                    //}
                }
            }
        }
        stage('generate KPI report') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                catchError(buildResult: 'SUCCESS', stageResult: 'FAILURE') {
                    script {
                        powershell(script: """
                            python ./main_kpi_report.py --type ${type} --int_release ${int_release} \
--release_label ${BASELINE_VERSION}
                        """
                        )
                    }
                }
            }
        }
        stage('push results to artifactory') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                powershell(script: """
                python ./interact_with_artifactory.py --type ${type} --user uidg4627 --token ${artifactory_token} \
--pull_or_push push --int_release ${int_release} --release_label ${BASELINE_VERSION}
                """
                )
            }
        }
        stage('push results to influxdb') {
            options {
                timeout(time: STAGE_TIMEOUT_MIN, unit: MINUTES)
            }
            steps {
                script {
                    powershell(script: """
                    python ./main_analyze.py -db_server http://we00163vmx.we.de.int.automotive-wan.com:8086 -db_org Conti -db_bucket \
conmod_kpi_data -full -type ${type} -version ${BASELINE_VERSION}
                    """
                    )
                }
            }
        }
    }
    post {
        always {
            step([$class: 'LogParserPublisher', projectRulePath: parsing_rule, useProjectRule: true, showGraphs: true])
            script {
                if (manager.logContains('The overall result of the test is => 0')) {
                    echo 'Build is pass'
                } else {
                    manager.buildUnstable()
                }
            }
        }
    }
}
