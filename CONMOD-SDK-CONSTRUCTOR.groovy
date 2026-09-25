#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2021-2024 Continental Automotive Systems, Inc., all rights reserved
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

// Git - conmod-cm
def conmod_cm_branch = params.CM_BRANCH ? params.CM_BRANCH : 'master'
def conmod_cm_remote = 'buic-scm:p1/project/common/conmod-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
String stash_name = 'build-properties'
String klocwork_jobname = 'CONMOD-KLOCWORK'
String generate_swl_bundle_jobname = 'CONMOD-GENERATE-SWL-BUNDLE'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'PROJECT=' + params.PROJECT,
    'BASE_VERSION=' + params.BASE_VERSION,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'RELEASE_ID=' + params.RELEASE_ID,
    'BASELINE_VERSION=' + params.BASELINE_VERSION,
    'REPRODUCTION=' + params.REPRODUCTION,
    'PREVIOUS_BASELINE=' + params.PREVIOUS_BASELINE,
    'SWL_BUNDLE=' + params.SWL_BUNDLE,
    'KLOCWORK=' + params.KLOCWORK,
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
                    depth: 0, noTags: true,
                    reference: '',
                    shallow: true,
                    timeout: clone_timeout_minutes
                    ],
                    [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]
                ],
            ])

            /***********************************************/
            stage_name = 'Reproduction_check'
            /***********************************************/
            stage("${stage_name}")
            {
                if (params.REPRODUCTION) {
                    sh("bash ${checkout_to}/utils/reproduction.sh ${workspace} ${BASELINE_VERSION}")
                } else {
                    sh("bash ${checkout_to}/sdk/tag_creation.sh ${workspace} ${BASELINE_VERSION}")
                }
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Drivers'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/populate-drivers.sh \
                --workspace ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Documents'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/populate-documents.sh \
                --workspace ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Doxygen'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/populate-doxy.sh \
                --workspace ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Release'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/populate-release.sh \
                --workspace ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'SDK'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/populate-sdk.sh \
                --workspace ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'SDK-Constructor'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/generate-sdk-constructor.sh \
                --workspace ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION} --flavor ${FLAVOR}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Readme'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/generate-readme.sh \
                --workspace ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Archive_and_Upload'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("""bash ${checkout_to}/sdk/push-sdk.sh --workspace \
                ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                sh("""bash ${checkout_to}/utils/upload_google_test.sh --workspace \
                ${workspace} --release_id ${RELEASE_ID} --baseline ${BASELINE_VERSION}""")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Triggers'
            /***********************************************/
            stage("${stage_name}")
            {
                /* Klocwork Trigger */
                if (params.KLOCWORK) {
                    parameter_list = [
                        string(name: 'PROJECT', value: env.PROJECT),
                        string(name: 'BASE_VERSION', value: env.BASE_VERSION),
                        string(name: 'CAS_TARGET_HW', value: env.CAS_TARGET_HW),
                        string(name: 'RELEASE_ID', value: env.RELEASE_ID),             /* Release Id for SDK Constructor */
                        string(name: 'BASELINE_VERSION', value: env.BASELINE_VERSION),     /* For the SDK Constructor, baseline_version is the same as the baseline_name */
                        string(name: 'PREVIOUS_BASELINE', value: env.PREVIOUS_BASELINE),
                        string(name: 'CONMOD_CM_BRANCH', value: env.CM_BRANCH)
                    ]

                    echo "> Klocwork Jobname: '${klocwork_jobname}' > ${parameter_list.toString()}"
                    build job: klocwork_jobname,
                    wait: false,
                    parameters: parameter_list
                } /* End of Klocwork Trigger */

                /* Bundle Trigger */
                if (params.SWL_BUNDLE) {
                    parameter_list = [
                        string(name: 'RELEASE_ID', value: env.RELEASE_ID),                /* otp-sa515m-thick-3.y */
                        string(name: 'BASELINE_VERSION', value: env.BASELINE_VERSION),    /* otp-sa515m-thick-3.1.0.0 */
                        string(name: 'REPRODUCTION', value: env.REPRODUCTION),
                        string(name: 'CM_BRANCH', value: env.CM_BRANCH),                  /* master / redesign */
                    ]

                    echo "> Bundle Creator Jobname: '${generate_swl_bundle_jobname}' > ${parameter_list.toString()}"
                    build job: generate_swl_bundle_jobname,
                    wait: false,
                    parameters: parameter_list
                } /* End of Bundle Trigger */
            }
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
