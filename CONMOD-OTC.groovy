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

// Node
def build_node = 'conmod_baseline_build && dsu16 && conmod'

// Declare variables at global level
String parsing_rule = 'subaru'

node(build_node) {
//    def WORKSPACE = util.getWorkspace()
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    checkout_to_conmod = "${checkout_to}/conmod-cm"
    parsing_rule_path = "${checkout_to}/config/parsing/${parsing_rule}"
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
            }
            stage('Check Credentials') {
                sh('''
                set +x
                bash .launchers/conmod-cm/delivery/otc_check.sh \
                    --username "${OTC_USERID}" \
                    --password "${OTC_PASSWORD}" \
                    --domain "${OTC_USERDOMAIN}" \
                    --release_id "${RELEASE_ID}"
                '''
                )
            }
            stage('Otc-signing-Stage') {
                sh('''
                set +x
                bash .launchers/conmod-cm/delivery/otc_build.sh \
                    --workspace "${WORKSPACE}" \
                    --release_id "${RELEASE_ID}" \
                    --baseline "${OTC_BASELINE}" \
                    --username "${OTC_USERID}" \
                    --password "${OTC_PASSWORD}" \
                    --domain "${OTC_USERDOMAIN}" \
                    --flavor "${FLAVOR}"
                '''
                )
            }
        }
    } catch (err) {
        currentBuild.result = 'FAILURE'
        sh("echo 'OTC Signing Failed'")
    } finally {
        currentBuild.description = "${env.OTC_BASELINE}"
        /* Parser output has to be the last step so we can catch problems with metics and builds */
        step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path,
                                            unstableOnWarning: false, useProjectRule: true])
    } /* finally */
    deleteDir() // Cleaning for Next Execution
}
