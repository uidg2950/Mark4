#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2018-2024 Continental Automotive Systems, Inc., all rights reserved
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

// Nodes
def build_node = 'AWS_agent_test'

// Git - CM
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'ssh://dpvx004x.dp.us.automotive-wan.com:29418/p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
def stash_name = 'build-properties'

/* Composed */
def properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace

/* Calculate repo branch */
def repo_branch = "${CAS_TARGET_HW}" != "generic" ? "${env.PROJECT}-${env.CAS_TARGET_HW}-${env.BASE_VERSION}": "${env.PROJECT}-${env.BASE_VERSION}"

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'BASELINE_NAME=' +
/* From build parameters */
    'BASE_VERSION=' + params.BASE_VERSION,
    'BUILD_CLOBBER=' + params.BUILD_CLOBBER,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'BUILD_RPM=' + params.BUILD_RPM,
    'CAS_JOBS=' + params.CAS_JOBS,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'NEW_VERSION=' + params.NEW_VERSION,
    'PREVIOUS_BASELINE=' + params.PREVIOUS_BASELINE,
    'PROJECT=' + params.PROJECT,
    'PUSH_RESULTS=' + params.PUSH_RESULTS,
    'RELEASE_ID=' + params.RELEASE_ID,
    'SEND_TO=' + params.SEND_TO,
    'UPDATE_BANNER=' + params.UPDATE_BANNER,
    'FLAVOR=NOT_USED',
/* From gerrit trigger*/
/* From script */
    "REPO_BRANCH=${repo_branch}",
]


/* Main Execution */
node(build_node)
{
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    timestamps
    {
        checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])

        env_list.add("WORKSPACE=" + workspace)
        withEnv(env_list)
        {
            env.PROD_STR = ''
            if (env.FLAVOR == 'prod') {env.PROD_STR = 'P=1'}
            else if (env.FLAVOR == 'devel') {env.PROD_STR = 'P=0'}

            /***********************************************/
            stage_name = 'Repo'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("repo init -u buic-scm:p1/project/${env.PROJECT}/manifest -b ${env.REPO_BRANCH} -g all")
                if (! (fileExists('platform-framework/manifest') && fileExists('platform-hal/manifest')))
                {
                    sh("repo sync")
                }
                sh("repo sync -c -j4")
            } /* stage */

            /***********************************************/
            stage_name = 'Bootstrap'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("ssh -tt localhost \"cd ${env.WORKSPACE}; make M=1 clobber ${env.PROD_STR} CAS_TARGET_HW=${env.CAS_TARGET_HW}\"")
            } /* stage */

            /***********************************************/
            stage_name = 'Build'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("ssh -tt localhost \"cd ${env.WORKSPACE}; make ${env.PROD_STR} J=${CAS_JOBS} CAS_TARGET_HW=${env.CAS_TARGET_HW}\"")
                sh("ssh -tt localhost \"cd ${env.WORKSPACE}; make image ${env.PROD_STR} CAS_TARGET_HW=${env.CAS_TARGET_HW}\"")
            } /* stage */
        } /* withEnv */
    } /* timestap  */
    currentBuild.description = "${env.REPO_BRANCH}:J=${CAS_JOBS}"
}  /* node */
/* End Main Execution */
