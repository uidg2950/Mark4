/******************************************************************************
*
*  (c) 2020 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  HTP_CONFLUENCE_PACKAGE_OWNERS.groovy
*
*  Description: Executes confluence_package_owners_matrix.py in sequence of approved lines
*
*******************************************************************************/

/* Git */
String credentials = 'f5612192-0817-422a-a13f-db929e0bd784'
String url = 'buic-scm:p1/project/common/telematics-cm'
String devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'jenkins_working'

/* Notification */
String sendto = params.SEND_TO ? params.SEND_TO : '07WWMGTPINT@conti.de'

node('confluence') {
    git branch: devel_branch, credentialsId: credentials, url: url

    stage('Publish') {
        timestamps {
            try {
                timeout(90) {
                    sh("python3 confluence_package_owners_matrix.py ${params.PROJECT} ${params.SEND_TO}")
                } // timeout
            } catch (err) {
                /* Notify the good old people from SysInt */
                mail to: sendto,
                     subject: "Build for ${JOB_BASE_NAME} failed",
                     body: "Check your jobs! \n${JOB_BASE_NAME}-${BUILD_NUMBER}\n${BUILD_URL}"

                /* Mark the whole execution as failed */
                currentBuild.result = 'FAILURE'
            } /* try-catch */
        } /* timestamp */
    } /* stage */

    step([$class: 'LogParserPublisher',
            failBuildOnError: true,
            projectRulePath: 'config/parsing/confluence',
            unstableOnWarning: true,
            useProjectRule: true,])
} /* node */
