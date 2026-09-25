#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2020 - 2025 Aumovio, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  CONMOD-SBOM.groovy
*
*  Description: SBOM script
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

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'BASELINE_VERSION=' + params.BASELINE_VERSION,
/* From gerrit trigger*/
/* From script */
]

/* Main Execution */
node(build_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/conmod-cm"
    parsing_rule = "${checkout_to}/config/parsing/sdk"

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
            stage_name = 'Build_Setup'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("repo init -u buic-scm:p1/project/otp/manifest -b ${BASELINE_VERSION} -g all --quiet --repo-branch=stable-conti --repo-url=buic-scm:IIC_SW_Tools/git-repo --no-repo-verify")
                sh('repo sync -j4 --force-sync --force-broken --quiet')
                sh("make M=1 clobber CAS_TARGET_HW=${CAS_TARGET_HW}")
                sh("make")
                sh("make image")
                sh("make osrb-bundle")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'fetch_cbins'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("cp -r ${WORKSPACE}/package ${WORKSPACE}/refsource")
                sh("cp ${checkout_to}/sbom/fetch_cbins.sh ${WORKSPACE}")
                sh("bash ${WORKSPACE}/fetch_cbins.sh")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'file_elfscan'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("cp ${checkout_to}/sbom/file_elfscan.py ${WORKSPACE}")
                sh("unzip ${checkout_to}/sbom/ConMod_About.zip -d ${WORKSPACE}")
                sh("python3.9 ./file_elfscan.py -f ${WORKSPACE}/.build/prodfs  -t yes -l ${WORKSPACE}/Conmod_About/ -d 1 -c ${WORKSPACE}/folders.json -m 2")
                sh("python3.9 ./file_elfscan.py -f ${WORKSPACE}/.build/prodfs  -t yes -l ${WORKSPACE}/Conmod_About/ -d 1 -c ${WORKSPACE}/folders.json -m 3")
                sh("python3.9 ./file_elfscan.py -f ${WORKSPACE}/.build/prodfs  -t yes -l ${WORKSPACE}/Conmod_About/ -d 1 -c ${WORKSPACE}/folders.json -m 5")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Copying Output Artifacts'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("bash ${checkout_to}/sbom/sbom_artifacts.sh ${WORKSPACE} ${BASELINE_VERSION}")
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
            deleteDir()   /* Cleaning for Next Execution */
        }
    } /* finally */
} /* node */
/* End Main Execution */
