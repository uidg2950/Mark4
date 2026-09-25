/******************************************************************************
*
*  (c) 2020 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  HTP_CONFLUENCE_CONTINOUS_UPDATE_CHIPSET
*
*  Description: Executes confluence_klocwork_status.py in sequence of approved lines
*
*******************************************************************************/
/* From parameters */
List domains = domains.tokenize()

/* Environment */
Integer timeout_minutes = 15

/* Git */
String credentials = 'f5612192-0817-422a-a13f-db929e0bd784'
String url = 'buic-scm:p1/project/common/telematics-cm'
String devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'jenkins_working'

/* Notification */
String sendto = params.SEND_TO ? params.SEND_TO : '07WWMGTPINT@conti.de'

/* Main execution */
node('confluence') {
    stage('bootstrap') {
        git branch: devel_branch, credentialsId: credentials, url: url
    }

    for (domain in domains) {
        stage("${domain}") {
            try {
                timeout(timeout_minutes) {
                    sh("python3 confluence_continuous_update_domain.py ${params.PROJECT} ${domain}")
                } /* timeout */
            } catch (err) {
                echo err.toString()

                /* Notify Stakeholders */
                mail body: "Check your jobs! \n${JOB_NAME}-${BUILD_NUMBER}\n${BUILD_URL}",
                  subject: "Build for Confluence [${domain}] failed",
                       to: sendto

                currentBuild.result = 'FAILURE'
            } /* catch */
        } /* stage */
    } /* domains */

    step([$class: 'LogParserPublisher',
            failBuildOnError: true,
            projectRulePath: 'config/parsing/confluence',
            unstableOnWarning: true,
            useProjectRule: true,])
}
