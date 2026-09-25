#!/usr/bin/env groovy
@Library('pipeline-global-library')

// Node
def build_node = 'qh00431vmx.qh.us.int.automotive-wan.com'

env.TELEMATICS_CM_BRANCH = (params.TELEMATICS_CM_BRANCH) ? params.TELEMATICS_CM_BRANCH : 'conmod-cm'
env.CONMOD_CM_BRANCH = (params.CONMOD_CM_BRANCH) ? params.CONMOD_CM_BRANCH : 'master'

node(build_node) {
    def WORKSPACE = util.getWorkspace()
    try {
        timestamps {
            stage('Environment') {
                sh("echo 'Environment'")
                def scm_class = 'GitSCM'
                def dest_class = 'RelativeTargetDirectory'
                def check_path = "${WORKSPACE}/.repo"
                if (fileExists(check_path)) {
                    deleteDir()   /* Cleaning for Next Execution */
                }
                git_lock_mitigation(WORKSPACE)
                checkout([$class: scm_class,
                          branches: [[name: env.TELEMATICS_CM_BRANCH ]],
                          userRemoteConfigs: [[url: 'buic-scm:p1/project/common/telematics-cm.git']],
                           extensions: [[$class: dest_class, relativeTargetDir: '.launchers']]])
                // nesting conmod-cm
                checkout([$class: scm_class,
                          branches: [[name: env.CONMOD_CM_BRANCH ]],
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
                env.__TRUE = 'true'
                if (params.REPO2 != '') {
                    env.OPTIONS += " --second_repo ${params.REPO2}"
                }
                if (params.VERBOSE == env.__TRUE) {
                    env.OPTIONS += ' --verbose '
                }
                if (params.PATCH == env.__TRUE) {
                    env.OPTIONS += ' --patch '
                }
                sh """
                cd ${WORKSPACE};
                python3.9 ${env.WORKSPACE}/.launchers/conmod-cm/codecompare/repo_versions_compare.py \
                    -r ${params.REPO} -b ${params.BASE_VERSION} -m ${params.MODIFIED_VERSION} \
                    --host ${HOST} --port ${PORT} ${env.OPTIONS};
                """
                archiveArtifacts artifacts: 'html/**/*', allowEmptyArchive: true
            }
        }
    } catch (err) {
        currentBuild.result = 'FAILURE'
        sh("echo 'Code compare failed'")
    } finally {
        currentBuild.description = "compared ${params.REPO}: ${params.BASE_VERSION} to ${params.MODIFIED_VERSION}"
    } /* finally */
    deleteDir() // Cleaning for Next Execution
    git_lock_mitigation(WORKSPACE)
}

// mitigate existing git lock files
// deletes lock files which where not modfied the last 10 seconds...
def git_lock_mitigation(String workspace) {
    sh("echo 'Running git.lock mitigation:'; \
    lock_files=\$(find ${workspace} -name \"*.lock\" -type f); \
    for lock_file in \${lock_files[@]}; do \
        if [[ -f \"\${lock_file}\" ]] && [[ \$(( \$(date +%s) - \$(stat -c '%Y' \"\${lock_file}\") )) -ge 10 ]]; then \
            echo \"\${lock_file} present and expired, will be removed\"; \
            rm -fv \"\${lock_file}\" &>> '${workspace}/logs/WA_reset.log'; \
            if [[ -f \"\${lock_file}\" ]]; then \
                sudo rm -fv \"\${lock_file}\" 1>> '${workspace}/logs/WA_reset.log'; \
            fi; \
        fi; \
    done;")
}
