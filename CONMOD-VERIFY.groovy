#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// G. Variables
def workspace                                           // This will defined in the node context
def parsing_rule
def checkout_to
def clone_timeout_minutes = 20
def cleanup_ws = true
String properties_file = "${env.JOB_BASE_NAME}.properties"

// Nodes
def build_node = 'conmod_baseline_build && dsu16 && conmod'
String metrics_node = util.metrics_node
def windows_node = 'release_plan'
def packing_node = 'dsu16'

// Git - conmod-cm
def conmod_cm_branch = params.CM_BRANCH ? params.CM_BRANCH : 'master'
def conmod_cm_remote = 'buic-scm:p1/project/common/conmod-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
String stash_name = 'build-properties'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'DELIVERY_TYPE=' + params.DELIVERY_TYPE,
    'RELEASE_ID=' + params.RELEASE_ID,
    'BASELINE_VERSION=' + params.BASELINE_VERSION,
    'BUILD_NOTES=' + params.BUILD_NOTES,
/* From gerrit trigger*/
/* From script */
]

/* Main Execution */
node(build_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers/conmod-cm"
    parsing_rule = "${checkout_to}/config/parsing/sdk"

    deleteDir()   /* Cleaning for Next Execution */

    sh "touch ${workspace}/$properties_file"
    env_list.add('WORKSPACE=' + workspace)

    try {
        timestamps {
            checkout([
                $class: 'GitSCM',
                branches: [[name: "${conmod_cm_branch}"]],
                userRemoteConfigs: [[url: "${conmod_cm_remote}",
                credentialsId: "${credentials}"]],
                extensions: [[
                    $class: 'CloneOption',
                    depth: 0, noTags: true,
                    reference: '',
                    shallow: true,
                    timeout: clone_timeout_minutes
                    ],
                    [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]
                ],
            ])

            /***********************************************/
            stage_name = 'Validate_archives'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("bash ${checkout_to}/verify/validate_archives.sh --workspace ${WORKSPACE} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION} --delivery_type '${DELIVERY_TYPE}'")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Install_SDK'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("bash ${checkout_to}/sdk/sdk_installer.sh")
                sh("bash ${checkout_to}/verify/validate_sdk.sh --workspace ${WORKSPACE} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Validate_json_files'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("bash ${checkout_to}/verify/validate_jsons.sh --workspace ${WORKSPACE} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */
        }
    } catch (err) {
        currentBuild.result = 'FAILURE'
        env_list = util.updateList("BUILD_NOTES=Failed_on_${stage_name}", env_list)
        cleanup_ws = false
    } finally {
        util.saveEnvironment(workspace, properties_file, stash_name)
        env_list = util.updateEnvironment(stash_name, properties_file, env_list)
        withEnv(env_list) {
            currentBuild.description = "${env.BASELINE_VERSION}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: true, useProjectRule: true])
        } /* withEnv */

        if (cleanup_ws) {
            deleteDir() /* Cleaning for Next Execution */
        }
    } /* finally */
} /* node */
/* End Main Execution */
