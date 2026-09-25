#!/usr/bin/env groovy

// Node
def build_node = 'qh00431vmx.qh.us.int.automotive-wan.com'

node(build_node) {
    def WORKSPACE = util.getWorkspace()
    try {
        timestamps {
            stage('Environment') {
                sh("echo 'Environment'")
                def scm_class = 'GitSCM'
                def dest_class = 'RelativeTargetDirectory'
                checkout([$class: scm_class,
                          branches: [[name: TELEMATICS_CM_BRANCH ]],
                          userRemoteConfigs: [[url: 'buic-scm:p1/project/common/telematics-cm.git']],
                           extensions: [[$class: dest_class, relativeTargetDir: '.launchers']]])
                // nesting conmod-cm
                checkout([$class: scm_class,
                          branches: [[name: CONMOD_CM_BRANCH ]],
                          userRemoteConfigs: [[url: 'buic-scm:p1/project/common/conmod-cm.git']],
                          extensions: [[$class: dest_class, relativeTargetDir: '.launchers/conmod-cm']]])
                // install needed python libs...
                try {
                    // Protected code
                    sh "python3.9 -c 'import pygments'"
                }
                catch (ImportError) {
                    sh 'python3.9 -m pip install pygments==2.9.0'
                }
                try {
                    // Protected code
                    sh "python3.9 -c 'import binaryornot'"
                }
                catch (ImportError) {
                    sh 'python3.9 -m pip install binaryornot==0.4.4'
                }
                try {
                    // Protected code
                    sh "python3.9 -c 'import chardet'"
                }
                catch (ImportError) {
                    sh 'python3.9 -m pip install chardet==3.0.4'
                }
                try {
                    // Protected code
                    sh "python3.9 -c 'import magic'"
                }
                catch (ImportError) {
                    sh 'python3.9 -m pip install python-magic==0.4.27'
                }
            }
            stage('Init') {
                sh "cd ${WORKSPACE}; rm -rf html; rm -rf patch"
            }
            stage('Code compare') {
                env.OPTIONS = ''
                // duplicate string literals lint error, so:
                DOUBLE_QUOTES = '"'
                if (params.VERBOSE == 'true') {
                    env.OPTIONS += ' --verbose '
                }
                if (params.EXCLUDE != 'None') {
                    env.OPTIONS += ' --exclude '
                    env.OPTIONS += params.EXCLUDE
                }
                if (params.COMPARE_PATCHES) {
                    env.OPTIONS += ' --apply_patches '
                    env.OPTIONS += ' --cas_target_hw ' + params.CAS_TARGET_HW
                    env.OPTIONS += ' --hw_variant ' + params.HW_VARIANT
                    if (params.ADDITIONAL_EXPORTS != '') {
                        env.OPTIONS += ' --additional_exports "' + params.ADDITIONAL_EXPORTS + DOUBLE_QUOTES
                    }
                    env.OPTIONS += ' --project ' + params.CMP_PROJECT
                    env.OPTIONS += ' --prj_manifest ' + params.MANIFEST_REPO + DOUBLE_QUOTES
                    env.OPTIONS += ' --base_mfst_version "' + params.BASE_MANIFEST_VERSION + DOUBLE_QUOTES
                    if (params.NEW_MANIFEST_COMMIT_REF != '') {
                        env.OPTIONS += ' --manifest_commit_ref "' + params.NEW_MANIFEST_COMMIT_REF + DOUBLE_QUOTES
                    }
                    if (params.NEW_MAIN_COMMIT_REF != '') {
                        env.OPTIONS += ' --main_commit_ref "' + params.NEW_MAIN_COMMIT_REF + DOUBLE_QUOTES
                    }
                    if (params.NEW_PATCHES_COMMIT_REF != '') {
                        env.OPTIONS += ' --patches_commit_ref "' + params.NEW_PATCHES_COMMIT_REF + DOUBLE_QUOTES
                    }
                }
                sh """
                cd ${WORKSPACE};
                python3.9 ${env.WORKSPACE}/.launchers/conmod-cm/codecompare/otp_rebase_helper.py \
                    -b ${BASE_VERSION} -n ${NEW_VERSION} --host ${HOST} --port ${PORT} ${OPTIONS};
                """
                archiveArtifacts artifacts: 'html/**/*', allowEmptyArchive: true
            }
        }
    } catch (err) {
        currentBuild.result = 'FAILURE'
        sh("echo 'Code compare failed'")
    } finally {
        currentBuild.description = "Compare: ${params.BASE_VERSION} to ${params.NEW_VERSION}"
    } /* finally */
    deleteDir() // Cleaning for Next Execution
}
