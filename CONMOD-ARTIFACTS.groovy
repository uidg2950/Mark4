#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2020-2024 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  CONMOD-BUILD.groovy
*
*  Description: build Conmod
*
*******************************************************************************/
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

// Git - conmod-cm
def conmod_cm_branch = params.CM_BRANCH ? params.CM_BRANCH : 'master'
def conmod_cm_remote = 'buic-scm:p1/project/common/conmod-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
String stash_name = 'build-properties'
String metafiles_updater_jobname = 'CONMOD-METAFILES-UPDATER'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'DELIVERY_TYPE=' + params.DELIVERY_TYPE,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'RELEASE_ID=' + params.RELEASE_ID,
    'BASELINE_VERSION=' + params.BASELINE_VERSION,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'FLAVOR=' + params.FLAVOR,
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
                    depth: 0, noTags: false,
                    reference: '',
                    shallow: true,
                    timeout: clone_timeout_minutes
                    ],
                    [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]
                ],
            ])

            /***********************************************/
            stage_name = 'Generate_kernel_amend_and_MSM'
            /***********************************************/
            stage("${stage_name}")
            {
                env.PROD_STR = ''
                env.PUSH_RESULTS = 'true'
                if (env.FLAVOR == 'prod') {env.PROD_STR = 'P=1'}
                else if (env.FLAVOR == 'devel') {env.PROD_STR = 'P=0'}

                sh("repo init -u buic-scm:p1/project/otp/manifest -b ${env.BASELINE_VERSION} -g all --quiet --repo-branch=stable-conti --repo-url=buic-scm:IIC_SW_Tools/git-repo --no-repo-verify")
                sh('repo sync -j4 --force-sync --force-broken --quiet')
                sh("make linux ${env.PROD_STR} CAS_TARGET_HW=${env.CAS_TARGET_HW}")
                sh("bash ${checkout_to}/artifacts/delivery-artifact-collector.sh --workspace '${WORKSPACE}' --baseline_name ${BASELINE_VERSION}")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Test_Trigger_File'
            /***********************************************/
            stage("${stage_name}")
            {
                /* Test Trigger File */
                if (params.TEST_TRIGGER_FILE) {
                    sh("bash ${checkout_to}/metafiles/test_trigger_file.sh ${WORKSPACE} ${RELEASE_ID} ${BASELINE_VERSION}")
                    util.saveEnvironment(workspace, properties_file, stash_name)
                } /* End of Test Trigger File */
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
            deleteDir()   /* Cleaning for Next Execution */
        }
    } /* finally */
} /* node */
/* End Main Execution */
